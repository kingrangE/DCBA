package kingrangE.DCBA.mail;

import jakarta.servlet.http.HttpSession;
import kingrangE.DCBA.domain.User;
import kingrangE.DCBA.exception.UnauthorizedException;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.util.HtmlUtils;

import java.util.UUID;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api")
public class MailController {
    private final GuideSubscriptions subscriptions;

    @GetMapping("/users/me/mail-preferences")
    public MailPreferences preferences(HttpSession session) {
        return subscriptions.preferences(userId(session));
    }

    @PutMapping("/users/me/mail-preferences")
    public MailPreferences save(@RequestBody MailPreferences preferences, HttpSession session) {
        return subscriptions.save(userId(session), preferences);
    }

    // Link scanners may open a message's links. Only an explicit POST cancels delivery.
    @GetMapping(value="/mail/unsubscribe/{token}", produces=MediaType.TEXT_HTML_VALUE)
    public ResponseEntity<String> confirm(@PathVariable UUID token, CsrfToken csrf) {
        return page("학습 메일을 그만 받을까요?", """
                <p>다시 받고 싶을 때는 계정 설정에서 받을 요일과 분야를 선택해 주세요.</p>
                <form method="post"><input type="hidden" name="%s" value="%s"><button>메일 수신 해지</button></form>
                """.formatted(HtmlUtils.htmlEscape(csrf.getParameterName()), HtmlUtils.htmlEscape(csrf.getToken())));
    }

    @PostMapping(value="/mail/unsubscribe/{token}", produces=MediaType.TEXT_HTML_VALUE)
    public ResponseEntity<String> unsubscribe(@PathVariable UUID token) {
        subscriptions.unsubscribe(token);
        return page("메일 수신 해지 요청을 처리했어요.", "<p><a href=\"/guides/slow-writes.html\">실무 CS 가이드 읽기</a></p>");
    }

    private static ResponseEntity<String> page(String heading, String body) {
        String html = """
                <!doctype html><html lang="ko"><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
                <title>%s · DCBA</title><style>body{max-width:34rem;margin:12vh auto;padding:24px;color:#191f28;font:17px/1.7 system-ui,sans-serif}
                h1{font-size:1.7rem}button{font:inherit;background:#175ec6;color:white;padding:12px 18px;border:0;border-radius:12px;cursor:pointer}</style>
                <main><h1>%s</h1>%s</main></html>
                """.formatted(heading, heading, body);
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).header("Referrer-Policy", "no-referrer")
                .contentType(MediaType.parseMediaType("text/html;charset=UTF-8")).body(html);
    }

    private static long userId(HttpSession session) {
        if (session.getAttribute("loginUser") instanceof User user) return user.getId();
        throw new UnauthorizedException("로그인이 필요합니다.");
    }
}
