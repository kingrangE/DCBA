package kingrangE.DCBA.mail;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import jakarta.annotation.PreDestroy;
import org.commonmark.Extension;
import org.commonmark.ext.gfm.tables.TablesExtension;
import org.commonmark.node.AbstractVisitor;
import org.commonmark.node.Image;
import org.commonmark.parser.Parser;
import org.commonmark.renderer.html.HtmlRenderer;
import software.amazon.awssdk.retries.StandardRetryStrategy;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.sesv2.SesV2Client;
import software.amazon.awssdk.services.sesv2.model.Content;
import software.amazon.awssdk.services.sesv2.model.SesV2Exception;
import org.springframework.web.util.HtmlUtils;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.List;
import java.util.Map;

@Component
class GuideMailer {
    record Guide(long id, String scenario, String title, String summary, String body) {}

    private final String apiKey;
    private final String from;
    private final String region;
    private SesV2Client ses;
    private final List<Extension> extensions = List.of(TablesExtension.create());
    private final Parser parser = Parser.builder().extensions(extensions).build();
    private final HtmlRenderer renderer = HtmlRenderer.builder().extensions(extensions)
            .escapeHtml(true).sanitizeUrls(true)
            .attributeProviderFactory(context -> (node, tag, attrs) -> {
                if (tag.equals("table")) attrs.put("style", "width:100%;border-collapse:collapse");
                if (tag.equals("th") || tag.equals("td"))
                    attrs.put("style", "padding:8px;text-align:left;border-bottom:1px solid #dfe3e7");
            }).build();
    private final String base;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3)).build();
    private final ObjectMapper json = new ObjectMapper();

    GuideMailer(@Value("${RESEND_API_KEY:}") String apiKey,
                @Value("${DCBA_MAIL_FROM:}") String from,
                @Value("${DCBA_PUBLIC_URL:}") String base, @Value("${DCBA_MAIL_REGION:}") String region) {
        this.apiKey = apiKey.trim();
        this.region = region.trim();
        this.from = from.trim();
        this.base = base.trim().replaceAll("/+$", "");
    }

    boolean configured() {
        if (apiKey.isBlank() && region.isBlank() || from.isBlank() || base.isBlank()) return false;
        try {
            URI uri = URI.create(base);
            return "https".equals(uri.getScheme()) && uri.getHost() != null && uri.getUserInfo() == null
                    && uri.getRawPath().isEmpty() && uri.getQuery() == null && uri.getFragment() == null;
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    String provider() {
        return apiKey.isEmpty() ? "ses" : "resend";
    }

    private String renderBody(String markdown) {
        var document = parser.parse(markdown);
        // Never fetch a tracking image from generated copy.
        document.accept(new AbstractVisitor() {
            @Override public void visit(Image image) { image.unlink(); }
        });
        return renderer.render(document);
    }

    String payload(String email, List<Guide> guides, String token) {
        StringBuilder text = new StringBuilder();
        StringBuilder html = new StringBuilder("<div lang=\"ko\" style=\"max-width:640px;margin:auto;font:16px/1.8 sans-serif;color:#333d4b\">");
        for (Guide guide : guides) {
            String link = base + "/dashboard?exerciseId=" + guide.id();
            String article = base + "/guides/" + guide.id();
            text.append(guide.title()).append("\n\n").append(guide.summary()).append("\n\n")
                    .append(guide.body()).append("\n\n웹에서 읽기 ").append(article).append("\n문제 풀에서 이어보기 ").append(link).append("\n\n");
            html.append("<h2>").append(escape(guide.title())).append("</h2><p>")
                    .append(escape(guide.summary())).append("</p>");
            html.append(renderBody(guide.body()));
            html.append("<p><a href=\"").append(escape(article)).append("\">웹에서 읽기</a></p>");
            html.append("<p><a href=\"").append(escape(link)).append("\">문제 풀에서 이어보기</a></p><hr>");
        }
        String unsubscribe = base + "/api/mail/unsubscribe/" + token;
        text.append("메일 수신 해지 ").append(unsubscribe);
        html.append("<p><a href=\"").append(escape(unsubscribe)).append("\">메일 수신 해지</a></p></div>");
        String title = guides.getFirst().title();
        String subject = guides.size() == 1 ? title : title + " 외 " + (guides.size() - 1) + "편";
        try {
            return json.writeValueAsString(Map.of("from", from, "to", List.of(email), "subject", subject,
                    "html", html.toString(), "text", text.toString()));
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("메일 본문을 만들 수 없습니다.", e);
        }
    }

    int send(String key, String payload) throws IOException, InterruptedException {
        if (provider().equals("ses")) return sendSes(payload);
        var request = HttpRequest.newBuilder(URI.create("https://api.resend.com/emails")).timeout(Duration.ofSeconds(8))
                .header("Authorization", "Bearer " + apiKey).header("Content-Type", "application/json")
                .header("Idempotency-Key", key).POST(HttpRequest.BodyPublishers.ofString(payload)).build();
        return http.send(request, HttpResponse.BodyHandlers.discarding()).statusCode();
    }

    private synchronized SesV2Client ses() {
        if (ses == null) {
            ses = SesV2Client.builder().region(Region.of(region))
                    .overrideConfiguration(c -> c.retryStrategy(StandardRetryStrategy.builder().maxAttempts(1).build())
                            .apiCallTimeout(Duration.ofSeconds(10))).build();
        }
        return ses;
    }

    private int sendSes(String payload) throws IOException {
        var message = json.readTree(payload);
        try {
            ses().sendEmail(b -> b.fromEmailAddress(message.get("from").asText())
                    .destination(d -> d.toAddresses(message.get("to").get(0).asText()))
                    .content(c -> c.simple(m -> m.subject(utf8(message.get("subject").asText()))
                            .body(body -> body.html(utf8(message.get("html").asText()))
                                    .text(utf8(message.get("text").asText()))))));
            return 200;
        } catch (SesV2Exception e) {
            return e.statusCode();
        }
    }

    private static Content utf8(String value) {
        return Content.builder().charset("UTF-8").data(value).build();
    }

    @PreDestroy
    synchronized void close() {
        if (ses != null) ses.close();
    }

    private static String escape(String value) {
        return HtmlUtils.htmlEscape(value, "UTF-8");
    }
}
