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
                String style = switch (tag) {
                    case "h1", "h2", "h3", "h4", "h5", "h6" -> "margin:25px 0 9px;color:#191f28;font-size:18px;line-height:1.45";
                    case "p", "ul", "ol" -> "margin:0 0 14px";
                    case "a" -> "color:#175ec6;text-decoration:underline";
                    case "table" -> "width:100%;table-layout:fixed;border-collapse:collapse;margin:16px 0;font-size:14px";
                    case "th" -> "padding:10px 8px;text-align:left;background:#edf4ff;border-bottom:1px solid #dbe8fa;color:#194f91;word-wrap:break-word";
                    case "td" -> "padding:10px 8px;text-align:left;border-bottom:1px solid #e5e8eb;word-wrap:break-word";
                    case "code" -> "background:#f2f4f6;word-wrap:break-word";
                    case "pre" -> "margin:0 0 14px;padding:12px;background:#f2f4f6;white-space:pre-wrap;word-wrap:break-word";
                    default -> null;
                };
                if (style != null) attrs.put("style", style);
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
        StringBuilder text = new StringBuilder("안녕하세요, DCBA입니다.\n\n");
        String settings = base + "/mypage";
        StringBuilder html = new StringBuilder("""
                <!doctype html><html lang="ko"><head><meta charset="utf-8">
                <meta name="viewport" content="width=device-width,initial-scale=1">
                <meta name="color-scheme" content="light only">
                <title>실무 가이드 메일 · DCBA</title></head>
                <body style="margin:0;background-color:#f2f4f6">
                <table role="presentation" width="100%%" cellspacing="0" cellpadding="0" bgcolor="#f2f4f6">
                  <tr><td align="center" style="padding:24px 12px">
                    <table role="presentation" width="100%%" cellspacing="0" cellpadding="0" bgcolor="#ffffff"
                      style="max-width:600px;border:1px solid #e5e8eb;border-top:4px solid #3182f6;border-radius:16px">
                      <tr><td style="padding:25px 22px 21px;color:#333d4b;font-family:Arial,sans-serif">
                        <p style="margin:0 0 19px;font-size:17px;font-weight:bold;line-height:1.4;color:#191f28">
                          <img src="%s" width="23" height="23" alt="" style="vertical-align:middle;margin-right:7px">DCBA
                        </p>
                        <h1 style="margin:0 0 6px;color:#191f28;font-size:27px;line-height:1.3">실무 가이드</h1>
                        <p style="margin:0;font-size:15px;line-height:1.65;color:#4e5968">안녕하세요, DCBA입니다.</p>
                      </td></tr>
                """.formatted(escape(base + "/mail/dcba-mark.png")));
        for (Guide guide : guides) {
            String link = base + "/dashboard?exerciseId=" + guide.id();
            String article = base + "/guides/" + guide.id();
            text.append(guide.title()).append("\n\n").append(guide.summary()).append("\n\n")
                    .append(guide.body()).append("\n\n웹에서 읽기 ").append(article).append("\n문제 풀에서 이어보기 ").append(link).append("\n\n");
            html.append("""
                      <tr><td style="padding:0 22px 24px;color:#333d4b;font-family:Arial,sans-serif;
                        font-size:16px;line-height:1.7;word-break:keep-all;word-wrap:break-word">
                        <div style="padding:17px;background-color:#edf4ff;border-radius:12px">
                          <h2 style="margin:0 0 8px;color:#191f28;font-size:23px;line-height:1.4">%s</h2>
                          <p style="margin:0;color:#374f6b">%s</p>
                        </div>
                    """.formatted(escape(guide.title()), escape(guide.summary())));
            html.append(renderBody(guide.body()));
            html.append("""
                        <p style="margin:23px 0 5px">
                          <a href="%s" style="display:inline-block;padding:11px 16px;border-radius:10px;
                            background-color:#175ec6;color:#ffffff;font-weight:bold;text-decoration:none">문제 풀에서 이어보기</a>
                        </p>
                        <p style="margin:0"><a href="%s" style="display:inline-block;padding:8px 0;color:#175ec6">웹에서 읽기</a></p>
                      </td></tr>
                    """.formatted(escape(link), escape(article)));
        }
        String unsubscribe = base + "/api/mail/unsubscribe/" + token;
        text.append("다음 편지에서 만나요.\nDCBA 드림\n\n메일 설정 ").append(settings).append("\n메일 수신 해지 ").append(unsubscribe);
        html.append("""
                      <tr><td style="padding:20px 22px;border-top:1px solid #e5e8eb;font-family:Arial,sans-serif;
                        color:#333d4b;font-size:15px;line-height:1.7">
                        <p style="margin:0">다음 편지에서 만나요.<br><strong>DCBA 드림</strong></p>
                      </td></tr>
                      <tr><td style="padding:12px 22px;border-top:1px solid #e5e8eb;font-family:Arial,sans-serif;font-size:14px;line-height:1.65">
                        <a href="%s" style="display:inline-block;padding:5px 0;color:#4e5968">메일 설정</a>
                        &nbsp;·&nbsp;<a href="%s" style="display:inline-block;padding:5px 0;color:#4e5968">메일 수신 해지</a>
                      </td></tr>
                    </table>
                  </td></tr>
                </table>
                </body></html>
                """.formatted(escape(settings), escape(unsubscribe)));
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
