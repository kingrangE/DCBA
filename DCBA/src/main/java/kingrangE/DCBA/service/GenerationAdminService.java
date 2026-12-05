package kingrangE.DCBA.service;

import kingrangE.DCBA.domain.User;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.util.Arrays;
import java.util.Set;
import java.util.stream.Collectors;

@Service
public class GenerationAdminService {

    static final String PAUSE_KEY = "exercise:auto_generation_paused";

    private final StringRedisTemplate redis;
    private final long adminUserId;
    private final boolean automaticDefault;
    private final Set<Long> additionalAdminIds;

    public GenerationAdminService(
            StringRedisTemplate redis,
            @Value("${DCBA_ADMIN_USER_ID:0}") long adminUserId,
            @Value("${DCBA_ADDITIONAL_ADMIN_USER_IDS:}") String additionalAdminIds,
            @Value("${AUTO_GENERATION_ENABLED:true}") boolean automaticDefault) {
        this.redis = redis;
        this.adminUserId = adminUserId;
        this.automaticDefault = automaticDefault;
        this.additionalAdminIds = Arrays.stream(additionalAdminIds.split(","))
                .map(String::strip)
                .filter(id -> !id.isEmpty())
                .map(Long::valueOf)
                .collect(Collectors.toUnmodifiableSet());
    }

    public boolean isAdmin(User user) {
        Long id = user.getId();
        return id != null && id > 0 && (id == adminUserId || additionalAdminIds.contains(id));
    }

    public boolean isPaused() {
        String paused = redis.opsForValue().get(PAUSE_KEY);
        return paused == null ? !automaticDefault : !paused.equals("0");
    }

    public void setPaused(boolean paused) {
        redis.opsForValue().set(PAUSE_KEY, paused ? "1" : "0");
    }
}
