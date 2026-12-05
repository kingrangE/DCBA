package kingrangE.DCBA.dto.api;

import java.time.LocalDateTime;

import kingrangE.DCBA.domain.User;

public record UserResponse(
        Long id,
        String name,
        LocalDateTime createdAt,
        boolean admin,
        boolean googleLinked,
        String googleEmail) {

    public static UserResponse from(User user, boolean admin) {
        return new UserResponse(user.getId(), user.getName(), user.getCreatedAt(), admin,
                user.getGoogleSubject() != null, user.getGoogleEmail());
    }
}
