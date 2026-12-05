package kingrangE.DCBA.mail;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class GuideMailerTest {
    @Test
    void includesGuideLinksAndSubscriptionControlsWithoutRenderingTrackingImages() throws Exception {
        var mailer = new GuideMailer("", "guides@example.test", "https://dcba.example.test", "");
        var guide = new GuideMailer.Guide(42, "slow-write", "저장 지연 <예시>", "초기 관측입니다.",
                "![추적](https://tracker.example.test/pixel)\n\n| 구간 | 시간 |\n| --- | --- |\n| SQL | 2초 |");
        var payload = new ObjectMapper().readTree(mailer.payload("reader@example.test", guide, "unsubscribe-token"));

        assertThat(payload.get("subject").asText()).isEqualTo("저장 지연 <예시>");
        assertThat(payload.get("html").asText())
                .contains("저장 지연 &lt;예시&gt;", "<table",
                        "https://dcba.example.test/mail/dcba-mark.png", "안녕하세요, DCBA입니다.", "DCBA 드림")
                .containsOnlyOnce("<img")
                .doesNotContain("tracker.example.test");
        assertThat(payload.get("html").asText()).contains(
                "/dashboard?exerciseId=42", "/guides/42",
                "/mypage", "/api/mail/unsubscribe/unsubscribe-token");
        assertThat(payload.get("text").asText()).contains(
                "/dashboard?exerciseId=42", "/guides/42",
                "/mypage", "/api/mail/unsubscribe/unsubscribe-token");
    }
}
