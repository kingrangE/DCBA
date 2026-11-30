package kingrangE.DCBA.service;

import java.time.Instant;
import java.util.Locale;
import java.util.Set;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.http.HttpStatus;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

@Service
public class GoogleIdentityVerifier {
    private static final Set<String> ISSUERS = Set.of("https://accounts.google.com", "accounts.google.com");
    private final String clientId;
    // Nimbus caches Google's rotating signing keys and validates RS256 signatures and token timestamps.
    private final JwtDecoder decoder;

    @Autowired
    public GoogleIdentityVerifier(@Value("${GOOGLE_CLIENT_ID:}") String clientId) {
        this(clientId, NimbusJwtDecoder.withJwkSetUri("https://www.googleapis.com/oauth2/v3/certs").build());
    }

    GoogleIdentityVerifier(String clientId, JwtDecoder decoder) {
        this.clientId = clientId.trim();
        this.decoder = decoder;
    }

    public String clientId() {
        return clientId;
    }

    public record Identity(String subject, String email, String name) {}

    public Identity verify(String credential, String expectedNonce) {
        if (clientId.isEmpty()) throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Google 로그인 설정을 확인해 주세요.");
        if (credential == null || credential.length() > 16384 || credential.isBlank() || expectedNonce == null) {
            throw invalidToken();
        }
        try {
            return identity(decoder.decode(credential), expectedNonce);
        } catch (JwtException | IllegalArgumentException error) {
            throw invalidToken();
        }
    }

    Identity identity(Jwt jwt, String expectedNonce) {
        String issuer = jwt.getClaimAsString("iss");
        String subject = jwt.getSubject();
        String authorizedParty = jwt.getClaimAsString("azp");
        if (issuer == null || !ISSUERS.contains(issuer) || jwt.getAudience() == null || !jwt.getAudience().contains(clientId)
                || (authorizedParty != null && !clientId.equals(authorizedParty))
                || jwt.getExpiresAt() == null || !jwt.getExpiresAt().isAfter(Instant.now())
                || !expectedNonce.equals(jwt.getClaimAsString("nonce"))
                || subject == null || !subject.matches("[A-Za-z0-9._-]{1,255}")) {
            throw invalidToken();
        }
        String email = jwt.getClaimAsString("email");
        String hostedDomain = jwt.getClaimAsString("hd");
        // Google may have last verified a third-party mailbox years ago. Sign in by sub and omit that mailing address.
        if (!Boolean.TRUE.equals(jwt.getClaimAsBoolean("email_verified")) || email == null
                || email.length() > 254 || !email.matches("[^\\s@<>]+@[^\\s@<>]+")
                || !(email.toLowerCase(Locale.ROOT).endsWith("@gmail.com") || (hostedDomain != null && !hostedDomain.isBlank()))) {
            email = null;
        }
        return new Identity(subject, email, jwt.getClaimAsString("name"));
    }

    static ResponseStatusException invalidToken() {
        return new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Google 인증을 다시 진행해 주세요.");
    }
}
