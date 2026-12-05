package kingrangE.DCBA.controller;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;
import kingrangE.DCBA.domain.User;
import kingrangE.DCBA.service.*;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.web.server.ResponseStatusException;

class GoogleAuthControllerTest {
    private final GoogleIdentityVerifier verifier = mock(GoogleIdentityVerifier.class);
    private final GoogleAccountService accounts = mock(GoogleAccountService.class);
    private final GoogleAuthController controller = new GoogleAuthController(verifier, accounts, new GenerationAdminService(null, 0));

    @Test void sessionNonceIsConsumedAndSessionIdRotatesAtSignIn() {
        var session = new MockHttpSession();
        var request = new MockHttpServletRequest();
        request.setSession(session);
        String before = session.getId();
        when(verifier.clientId()).thenReturn("client-id");
        var config = controller.config(session);
        var nonce = config.getBody().nonce();
        assertThat(config.getHeaders().getCacheControl()).contains("no-store");
        assertThat(controller.config(session).getBody().nonce()).isEqualTo(nonce);
        var identity = new GoogleIdentityVerifier.Identity("google-id", "user@gmail.com", "reader");
        when(verifier.verify("credential", nonce)).thenReturn(identity);
        var account = new User(3L, "reader", "!", null, null);
        account.connectGoogle(identity.subject(), identity.email());
        when(accounts.signIn(identity, null)).thenReturn(account);
        var result = controller.login(new GoogleAuthController.Credential("credential", false), session, request);
        assertThat(result.googleEmail()).isEqualTo("user@gmail.com");
        assertThat(session.getAttribute("loginUser")).isSameAs(account);
        assertThat(session.getId()).isNotEqualTo(before);
        assertThat(session.getMaxInactiveInterval()).isEqualTo(604800);
        assertThat(controller.config(session).getBody().nonce()).isNotEqualTo(nonce);
    }

    @Test void signedInSessionCannotBeLinkedByAGuestLoginSubmission() {
        var session = new MockHttpSession();
        session.setAttribute("loginUser", new User(2L, "existing", "hash", null, null));
        when(verifier.clientId()).thenReturn("client-id");
        String nonce = controller.config(session).getBody().nonce();
        when(verifier.verify("credential", nonce)).thenReturn(new GoogleIdentityVerifier.Identity("google-id", null, "reader"));
        assertThatThrownBy(() -> controller.login(new GoogleAuthController.Credential("credential", false),
                session, new MockHttpServletRequest())).isInstanceOf(ResponseStatusException.class);
        verifyNoInteractions(accounts);
    }
}
