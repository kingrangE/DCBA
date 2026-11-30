package kingrangE.DCBA.service;

import static org.assertj.core.api.Assertions.*;
import kingrangE.DCBA.domain.User;
import kingrangE.DCBA.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.context.annotation.Import;
import org.springframework.web.server.ResponseStatusException;

@DataJpaTest
@Import({GoogleAccountService.class, UserService.class})
class GoogleAccountServiceTest {
    @Autowired GoogleAccountService accounts;
    @Autowired UserService passwords;
    @Autowired UserRepository users;

    @Test void aMatchingNameNeverLinksALegacyAccountAndTheSameSubjectAlwaysReturns() {
        passwords.signUp("reader", "secret");
        var original = passwords.login("reader", "secret");
        var google = new GoogleIdentityVerifier.Identity("subject-1", "one@gmail.com", "reader");
        var federated = accounts.signIn(google, null);
        assertThat(federated.getId()).isNotEqualTo(original.getId());
        assertThatThrownBy(() -> passwords.login(federated.getName(), "!")).isInstanceOf(UserRequestException.class);
        var again = accounts.signIn(new GoogleIdentityVerifier.Identity("subject-1", "two@gmail.com", "renamed"), null);
        assertThat(again.getId()).isEqualTo(federated.getId());
        assertThat(again.getGoogleEmail()).isEqualTo("two@gmail.com");
        assertThatThrownBy(() -> accounts.signIn(google, original.getId())).isInstanceOf(ResponseStatusException.class);
    }

    @Test void linkRequiresASignedInAccountAndPreservesItsPasswordAndId() {
        passwords.signUp("reader", "secret");
        User original = passwords.login("reader", "secret");
        var identity = new GoogleIdentityVerifier.Identity("sub-2", "reader@gmail.com", "different");
        accounts.signIn(identity, original.getId());
        assertThat(accounts.signIn(identity, null).getId()).isEqualTo(original.getId());
        assertThat(passwords.login("reader", "secret").getGoogleSubject()).isEqualTo("sub-2");
    }
}
