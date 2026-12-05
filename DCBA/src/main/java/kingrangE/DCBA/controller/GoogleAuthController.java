package kingrangE.DCBA.controller;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import java.time.Duration;
import java.util.UUID;
import kingrangE.DCBA.domain.User;
import kingrangE.DCBA.dto.api.UserResponse;
import kingrangE.DCBA.service.GenerationAdminService;
import kingrangE.DCBA.service.GoogleAccountService;
import kingrangE.DCBA.service.GoogleIdentityVerifier;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.util.WebUtils;

@RestController
@RequestMapping("/api/auth/google")
@RequiredArgsConstructor
public class GoogleAuthController {
    private static final String NONCE = "googleSignInNonce";
    private final GoogleIdentityVerifier verifier;
    private final GoogleAccountService accounts;
    private final GenerationAdminService admins;

    public record Configuration(String clientId, String nonce) {}
    public record Credential(String credential, boolean link) {}

    @GetMapping
    public ResponseEntity<Configuration> config(HttpSession session) {
        synchronized (WebUtils.getSessionMutex(session)) {
            String nonce = (String) session.getAttribute(NONCE);
            if (!verifier.clientId().isEmpty() && nonce == null) {
                nonce = UUID.randomUUID().toString();
                session.setAttribute(NONCE, nonce);
            }
            return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(new Configuration(verifier.clientId(), nonce));
        }
    }

    @PostMapping
    public UserResponse login(@RequestBody Credential token, HttpSession session, HttpServletRequest request) {
        synchronized (WebUtils.getSessionMutex(session)) {
            String nonce = (String) session.getAttribute(NONCE);
            var identity = verifier.verify(token.credential(), nonce);
            session.removeAttribute(NONCE);
            User previous = (User) session.getAttribute("loginUser");
            if (token.link() != (previous != null)) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "현재 로그인 상태를 확인한 뒤 다시 시도해 주세요.");
            }
            Long previousId = previous == null ? null : previous.getId();
            User user;
            try {
                user = accounts.signIn(identity, previousId);
            } catch (DataIntegrityViolationException concurrentRegistration) {
                // A concurrent first login may have just claimed this subject or display name.
                try {
                    user = accounts.signIn(identity, previousId);
                } catch (DataIntegrityViolationException conflict) {
                    throw new ResponseStatusException(HttpStatus.CONFLICT, "계정 정보를 다시 확인해 주세요.");
                }
            }
            request.changeSessionId();
            session.setAttribute("loginUser", user);
            session.setMaxInactiveInterval((int) Duration.ofDays(7).toSeconds());
            return UserResponse.from(user, admins.isAdmin(user));
        }
    }
}
