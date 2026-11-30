package kingrangE.DCBA.service;

import static org.assertj.core.api.Assertions.*;

import com.nimbusds.jose.*;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.gen.RSAKeyGenerator;
import com.nimbusds.jwt.*;
import java.time.Instant;
import java.util.Date;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.web.server.ResponseStatusException;

class GoogleIdentityVerifierTest {
    private static String signed(RSAKey key, String audience, String email) throws JOSEException {
        var claims = new JWTClaimsSet.Builder().issuer("https://accounts.google.com").audience(audience)
                .subject("immutable-id").claim("nonce", "browser-nonce").claim("email", email)
                .claim("email_verified", true).expirationTime(Date.from(Instant.now().plusSeconds(300))).build();
        var jwt = new SignedJWT(new JWSHeader(JWSAlgorithm.RS256), claims);
        jwt.sign(new RSASSASigner(key));
        return jwt.serialize();
    }

    @Test void verifiesSignatureAudienceNonceAndMailOwnership() throws Exception {
        var key = new RSAKeyGenerator(2048).generate();
        var verifier = new GoogleIdentityVerifier("client", NimbusJwtDecoder.withPublicKey(key.toRSAPublicKey()).build());
        String credential = signed(key, "client", "reader@gmail.com");
        assertThat(verifier.verify(credential, "browser-nonce").email()).isEqualTo("reader@gmail.com");
        assertThat(verifier.verify(signed(key, "client", "reader@example.com"), "browser-nonce").email()).isNull();
        assertThatThrownBy(() -> verifier.verify(credential, "other-browser")).isInstanceOf(ResponseStatusException.class);
        assertThatThrownBy(() -> verifier.verify(signed(key, "wrong-client", "reader@gmail.com"), "browser-nonce")).isInstanceOf(ResponseStatusException.class);
        assertThatThrownBy(() -> verifier.verify(signed(new RSAKeyGenerator(2048).generate(), "client", "reader@gmail.com"), "browser-nonce")).isInstanceOf(ResponseStatusException.class);
    }
}
