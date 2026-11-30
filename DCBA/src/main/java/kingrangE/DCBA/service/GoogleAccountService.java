package kingrangE.DCBA.service;

import java.util.UUID;
import kingrangE.DCBA.domain.User;
import kingrangE.DCBA.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
@RequiredArgsConstructor
public class GoogleAccountService {
    private final UserRepository users;

    @Transactional
    public User signIn(GoogleIdentityVerifier.Identity identity, Long signedInUserId) {
        User linked = users.findByGoogleSubject(identity.subject()).orElse(null);
        User account;
        if (signedInUserId != null) {
            account = users.findByIdForUpdate(signedInUserId).orElseThrow();
            if ((linked != null && !linked.getId().equals(account.getId()))
                    || (account.getGoogleSubject() != null && !identity.subject().equals(account.getGoogleSubject()))) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "이미 다른 계정과 연결되어 있어요.");
            }
        } else if (linked != null) {
            account = users.findByIdForUpdate(linked.getId()).orElseThrow();
        } else {
            String name = identity.name() == null ? "" : identity.name().strip().replaceAll("\\p{C}", "");
            name = name.substring(0, name.offsetByCodePoints(0, Math.min(10, name.codePointCount(0, name.length()))));
            if (name.isBlank() || users.findByName(name).isPresent()) {
                name = "G" + UUID.randomUUID().toString().replace("-", "").substring(0, 9);
            }
            // A federated-only account has no usable local password hash.
            account = new User(name, "!");
        }
        account.connectGoogle(identity.subject(), identity.email());
        return users.saveAndFlush(account);
    }
}
