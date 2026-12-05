package kingrangE.DCBA.mail;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class GuideMailerTest {
    @Test
    void includesEachGuidesLinksAndSubscriptionControlsWithoutRenderingTrackingImages() throws Exception {
        var mailer = new GuideMailer("", "guides@example.test", "https://dcba.example.test", "");
        var guides = List.of(
                new GuideMailer.Guide(42, "slow-write", "저장 지연 <예시>", "초기 관측입니다.",
                        "![추적](https://tracker.example.test/pixel)\n\n| 구간 | 시간 |\n| --- | --- |\n| SQL | 2초 |"),
                new GuideMailer.Guide(43, "stale-cache", "캐시 갱신", "응답의 버전을 확인합니다.", "## 첫 단서\n\n본문"));
        var payload = new ObjectMapper().readTree(mailer.payload("reader@example.test", guides, "unsubscribe-token"));

        assertThat(payload.get("subject").asText()).isEqualTo("저장 지연 <예시> 외 1편");
        assertThat(payload.get("html").asText())
                .contains("저장 지연 &lt;예시&gt;", "<table", "캐시 갱신",
                        "https://dcba.example.test/mail/dcba-mark.png", "안녕하세요, DCBA입니다.", "DCBA 드림")
                .containsOnlyOnce("<img")
                .doesNotContain("tracker.example.test");
        assertThat(payload.get("html").asText()).contains(
                "/dashboard?exerciseId=42", "/dashboard?exerciseId=43", "/guides/42", "/guides/43",
                "/mypage", "/api/mail/unsubscribe/unsubscribe-token");
        assertThat(payload.get("text").asText()).contains(
                "/dashboard?exerciseId=42", "/dashboard?exerciseId=43", "/guides/42", "/guides/43",
                "/mypage", "/api/mail/unsubscribe/unsubscribe-token");
    }
}
