package kingrangE.DCBA.mail;

import kingrangE.DCBA.config.SecurityConfig;
import kingrangE.DCBA.domain.User;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.UUID;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WebMvcTest(MailController.class)
@Import(SecurityConfig.class)
class MailControllerTest {
    @Autowired MockMvc mvc;
    @MockitoBean GuideSubscriptions subscriptions;

    @Test void mailScannerCannotCancelAndConfirmationNeedsItsFormToken() throws Exception {
        var token = UUID.randomUUID();
        String path = "/api/mail/unsubscribe/" + token;
        var session = new MockHttpSession();
        var page = mvc.perform(get(path).session(session)).andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith("text/html"))
                .andExpect(header().string("Referrer-Policy", "no-referrer")).andReturn();
        var csrf = (CsrfToken) page.getRequest().getAttribute("_csrf");
        mvc.perform(post(path).session(session)).andExpect(status().isForbidden());
        verifyNoInteractions(subscriptions);
        mvc.perform(post(path).session(session).param(csrf.getParameterName(), csrf.getToken())).andExpect(status().isOk());
        verify(subscriptions).unsubscribe(token);
    }

    @Test void preferencesOnlyReadForSessionOwner() throws Exception {
        var path = "/api/users/me/mail-preferences";
        mvc.perform(get(path)).andExpect(status().isUnauthorized());
        var session = new MockHttpSession();
        session.setAttribute("loginUser", new User(7L, "reader", "hash", null, null));
        when(subscriptions.preferences(7L)).thenReturn(MailPreferences.OFF);
        mvc.perform(get(path + "?userId=99").session(session)).andExpect(status().isOk())
                .andExpect(jsonPath("$.enabled").value(false)).andExpect(jsonPath("$.counts.length()").value(7));
        mvc.perform(put(path).session(session).contentType("application/json").content("{}")).andExpect(status().isForbidden());
    }
}
