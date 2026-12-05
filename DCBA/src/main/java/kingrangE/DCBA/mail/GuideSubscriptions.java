package kingrangE.DCBA.mail;

import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import kingrangE.DCBA.domain.Subject;
import kingrangE.DCBA.domain.User;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
@Slf4j
public class GuideSubscriptions {
    static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");
    private final JdbcTemplate jdbc;
    private final NamedParameterJdbcTemplate named;
    private final EntityManager users;
    private final GuideMailer mailer;
    private final String randomOrder;
    private final TransactionTemplate transactions;

    public GuideSubscriptions(JdbcTemplate jdbc, EntityManager users, GuideMailer mailer,
                              @Value("${dcba.database.postgres:false}") boolean postgres, PlatformTransactionManager transactionManager) {
        this.transactions = new TransactionTemplate(transactionManager);
        this.jdbc = jdbc;
        this.named = new NamedParameterJdbcTemplate(jdbc);
        this.users = users;
        this.mailer = mailer;
        this.randomOrder = postgres ? "random()" : "rand()";
    }

    private record Subscription(MailPreferences prefs, String token, LocalDate next, LocalDate last,
                                String key, String payload, String email, String provider, boolean claimed) {}

    private static Subscription read(ResultSet row, int index) throws SQLException {
        var counts = Arrays.stream(row.getString("weekday_counts").split(",")).map(Integer::parseInt).toList();
        String fields = row.getString("subjects");
        Set<Subject> subjects = fields.isEmpty() ? Set.of() : Arrays.stream(fields.split(","))
                .map(Subject::valueOf).collect(Collectors.toSet());
        return new Subscription(new MailPreferences(row.getBoolean("enabled"), counts, subjects),
                row.getString("unsubscribe_token"), row.getObject("next_date", LocalDate.class),
                row.getObject("last_prepared", LocalDate.class), row.getString("pending_key"),
                row.getString("pending_payload"), row.getString("subscribed_email"), row.getString("pending_provider"), row.getBoolean("claimed"));
    }

    private Subscription find(long id, boolean lock) {
        var rows = jdbc.query("select * from mail_subscription where user_id=?" + (lock ? " for update" : ""),
                GuideSubscriptions::read, id);
        return rows.isEmpty() ? null : rows.getFirst();
    }

    public MailPreferences preferences(long userId) {
        Subscription row = find(userId, false);
        return row == null ? MailPreferences.OFF : row.prefs();
    }

    @Transactional
    public MailPreferences save(long userId, MailPreferences prefs) {
        var user = users.find(User.class, userId, LockModeType.PESSIMISTIC_WRITE);
        if (user == null) throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "다시 로그인해 주세요.");
        String email = user.getGoogleEmail();
        if (prefs.enabled() && (email == null || email.isBlank()))
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "확인된 Google 이메일로 로그인해 주세요.");
        if (prefs.enabled() && !mailer.configured())
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "현재 메일 발송 준비 중입니다. 잠시 후 다시 신청해 주세요.");
        Subscription row = find(userId, true);
        if (row != null && row.prefs().equals(prefs) && (!prefs.enabled() || email.equals(row.email()))) return prefs;

        var now = ZonedDateTime.now(SEOUL);
        LocalDate first = now.toLocalDate();
        if (!now.toLocalTime().isBefore(LocalTime.of(9, 0)) || row != null && first.equals(row.last()))
            first = first.plusDays(1);
        String counts = prefs.counts().stream().map(String::valueOf).collect(Collectors.joining(","));
        String subjects = prefs.subjects().stream().sorted().map(Enum::name).collect(Collectors.joining(","));
        LocalDate next = prefs.nextOnOrAfter(first);
        String token = row != null && prefs.enabled() && row.prefs().enabled() && email.equals(row.email())
                ? row.token() : UUID.randomUUID().toString();
        if (row == null) {
            jdbc.update("""
                    insert into mail_subscription(user_id, enabled, weekday_counts, subjects, unsubscribe_token, next_date, subscribed_email)
                    values (?,?,?,?,?,?,?)
                    """, userId, prefs.enabled(), counts, subjects, token, next, prefs.enabled() ? email : null);
        } else {
            jdbc.update("""
                    update mail_subscription set enabled=?, weekday_counts=?, subjects=?, unsubscribe_token=?, next_date=?,
                    subscribed_email=?, pending_payload=null, pending_key=null where user_id=?
                    """, prefs.enabled(), counts, subjects, token, next, prefs.enabled() ? email : null, userId);
        }
        return prefs;
    }

    @Transactional
    public void unsubscribe(UUID token) {
        jdbc.update("""
                update mail_subscription set enabled=false, next_date=null, pending_key=null, pending_payload=null,
                subscribed_email=null where unsubscribe_token=? and enabled=true
                """, token.toString());
    }

    List<Long> due(LocalDate today, long after) {
        return jdbc.queryForList("""
                select user_id from mail_subscription where enabled=true and user_id>?
                  and (next_date<=? or (last_prepared=? and pending_key is not null and claimed=false and pending_provider=?))
                order by user_id limit 100
                """, Long.class, after, today, today, mailer.provider());
    }

    @Transactional
    public void reserve(long userId, LocalDate today) {
        Subscription row = find(userId, true);
        if (row == null || !row.prefs().enabled() || row.next() == null || row.next().isAfter(today)
                || today.equals(row.last())) return;
        if (!verified(userId, row)) {
            unsubscribe(UUID.fromString(row.token()));
            return;
        }
        LocalDate next = row.prefs().nextOnOrAfter(today.plusDays(1));
        List<GuideMailer.Guide> guides = row.prefs().receivesOn(today) ? named.query("""
                select g.exercise_id, g.scenario_key, g.title, g.summary, g.body
                from reviewed_guide g join exercise e on e.id=g.exercise_id
                where e.subject in (:subjects)
                  and not exists (select 1 from mail_guide_history h where h.user_id=:user
                                  and (h.exercise_id=g.exercise_id or h.scenario_key=g.scenario_key))
                  and not exists (select 1 from banned_exercise b where b.user_id=:user and b.exercise_id=g.exercise_id)
                order by %s limit 1
                """.formatted(randomOrder),
                Map.of("subjects", row.prefs().subjects().stream().map(Enum::name).toList(), "user", userId),
                (r, i) -> new GuideMailer.Guide(r.getLong(1), r.getString(2), r.getString(3), r.getString(4), r.getString(5))) : List.of();
        String key = null;
        String payload = null;
        if (!guides.isEmpty()) {
            var guide = guides.getFirst();
            jdbc.update("insert into mail_guide_history(user_id, exercise_id, scenario_key, issue_date) values (?,?,?,?)",
                    userId, guide.id(), guide.scenario(), today);
            key = UUID.randomUUID().toString();
            payload = mailer.payload(row.email(), guide, row.token());
        }
        jdbc.update("update mail_subscription set last_prepared=?, next_date=?, pending_key=?, pending_payload=?, pending_provider=?, claimed=false where user_id=?",
                today, next, key, payload, mailer.provider(), userId);
    }

    private boolean verified(long userId, Subscription row) {
        User user = users.find(User.class, userId);
        return user != null && row.email() != null && row.email().equals(user.getGoogleEmail());
    }

    public void deliver(long userId, LocalDate today) {
        // SES has no provider idempotency key. Persist the claim before calling AWS, then recheck consent.
        String sesClaim = mailer.provider().equals("ses") ? transactions.execute(s -> claim(userId, today)) : null;
        if (mailer.provider().equals("ses") && sesClaim == null) return;
        transactions.executeWithoutResult(s -> send(userId, today, sesClaim));
    }

    private boolean canSend(Subscription row, LocalDate today) {
        return row != null && row.prefs().enabled() && row.key() != null && today.equals(row.last())
                && mailer.provider().equals(row.provider());
    }

    private String claim(long userId, LocalDate today) {
        Subscription row = find(userId, true);
        if (!canSend(row, today) || row.claimed()) return null;
        jdbc.update("update mail_subscription set claimed=true where user_id=?", userId);
        return row.key();
    }

    private void send(long userId, LocalDate today, String claim) {
        Subscription row = find(userId, true);
        if (!canSend(row, today) || claim != null && !row.key().equals(claim)) return;
        if (!verified(userId, row)) {
            unsubscribe(UUID.fromString(row.token()));
            return;
        }
        // A previously attempted batch may have reached the provider. Keep its history and retire the multi-guide payload.
        long reservedGuides = jdbc.queryForObject(
                "select count(*) from mail_guide_history where user_id=? and issue_date=?", Long.class, userId, today);
        if (reservedGuides > 1) {
            clearPending(userId);
            return;
        }
        // Resend retries reuse the immutable same-day payload and its 24-hour provider idempotency key.
        try {
            int status = mailer.send(row.key(), row.payload());
            if (status >= 200 && status < 300) {
                clearPending(userId);
            } else {
                if (claim != null && status == 429) {
                    jdbc.update("update mail_subscription set claimed=false where user_id=?", userId);
                }
                log.warn("Guide mail provider returned {} for batch {}", status, row.key());
            }
        } catch (IOException e) {
            log.warn("Guide mail provider connection failed for batch {}", row.key());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private void clearPending(long userId) {
        jdbc.update("update mail_subscription set pending_key=null,pending_payload=null where user_id=?", userId);
    }
}
