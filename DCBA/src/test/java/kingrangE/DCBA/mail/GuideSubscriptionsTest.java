package kingrangE.DCBA.mail;

import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import kingrangE.DCBA.domain.Subject;
import kingrangE.DCBA.domain.User;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.transaction.support.TransactionTemplate;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Executors;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class GuideSubscriptionsTest {
    private JdbcTemplate jdbc;
    private TransactionTemplate tx;
    private GuideSubscriptions service;
    private User user;
    private EntityManager em;
    private final List<String> attemptedKeys = new ArrayList<>();
    private final List<String> attemptedBodies = new ArrayList<>();
    private final LocalDate monday = LocalDate.of(2030, 1, 7);

    @BeforeEach void setUp() throws Exception {
        var db = new DriverManagerDataSource("jdbc:h2:mem:" + UUID.randomUUID() + ";MODE=PostgreSQL;DB_CLOSE_DELAY=-1", "sa", "");
        jdbc = new JdbcTemplate(db);
        tx = new TransactionTemplate(new DataSourceTransactionManager(db));
        jdbc.execute("create table \"user\"(id bigint primary key)");
        jdbc.execute("insert into \"user\" values (1)");
        for (String statement : Files.readString(Path.of("../LLM-Server/migrations/postgres/008_mail.sql")).split(";"))
            if (!statement.isBlank()) jdbc.execute(statement);
        jdbc.execute("create table exercise(id bigint primary key, subject varchar)");
        jdbc.execute("create table reviewed_guide(exercise_id bigint primary key, scenario_key varchar, title varchar, summary varchar, body varchar)");
        jdbc.execute("create table banned_exercise(user_id bigint, exercise_id bigint)");
        user = new User(1L, "reader", "hash", null);
        user.connectGoogle("subject", "reader@example.com");
        em = mock(EntityManager.class);
        when(em.find(User.class, 1L, LockModeType.PESSIMISTIC_WRITE)).thenReturn(user);
        when(em.find(User.class, 1L)).thenReturn(user);
        GuideMailer fake = new GuideMailer("test", "dcba@example.com", "https://example.com", "") {
            @Override int send(String key, String payload) {
                attemptedKeys.add(key);
                attemptedBodies.add(payload);
                return attemptedKeys.size() == 1 ? 503 : 200;
            }
        };
        service = new GuideSubscriptions(jdbc, em, fake, true, tx.getTransactionManager());
    }

    private void seed(long id, String field, String scenario) {
        jdbc.update("insert into exercise values (?,?)", id, field);
        jdbc.update("insert into reviewed_guide values (?,?,?,?,?)", id, scenario, "글 " + id, "소개", "## 근거\n\n<script></script>\n\n|구간|시간|\n|---|---|\n|SQL|8ms|");
    }

    @Test void selectionReservationAndProviderRetriesRemainStable() throws Exception {
        seed(101, "DATABASE", "lock");
        seed(102, "COMPUTER_NETWORK", "tcp");
        seed(103, "DATABASE", "hidden");
        jdbc.update("insert into banned_exercise values(1,103)");
        jdbc.update("insert into exercise values(104,'DATABASE')"); // Unreviewed
        var prefs = new MailPreferences(true, List.of(3, 0, 1, 0, 0, 0, 0), Set.of(Subject.DATABASE));
        assertThat(service.preferences(1)).isEqualTo(MailPreferences.OFF);
        service.save(1, prefs);
        assertThat(service.preferences(1)).isEqualTo(prefs);
        jdbc.update("update mail_subscription set next_date=?", monday);
        try (var workers = Executors.newFixedThreadPool(2)) {
            Runnable reserve = () -> tx.executeWithoutResult(s -> service.reserve(1, monday));
            var a = workers.submit(reserve);
            var b = workers.submit(reserve);
            a.get();
            b.get();
        }
        assertThat(jdbc.queryForList("select exercise_id from mail_guide_history", Long.class)).containsExactly(101L);
        assertThat(service.due(monday, 0)).containsExactly(1L);
        service.deliver(1, monday);
        service.deliver(1, monday);
        service.deliver(1, monday);
        assertThat(attemptedKeys).hasSize(2);
        assertThat(attemptedKeys.get(1)).isEqualTo(attemptedKeys.getFirst());
        assertThat(attemptedBodies.get(1)).isEqualTo(attemptedBodies.getFirst()).contains("/dashboard?exerciseId=101", "/guides/101", "&lt;script&gt;", ">근거</h2>", "<table");
        assertThat(service.due(monday, 0)).isEmpty();
        // A republished version of the same incident must not be resent.
        jdbc.update("delete from reviewed_guide where exercise_id=101");
        seed(105, "DATABASE", "lock");
        service.reserve(1, monday.plusDays(2));
        service.deliver(1, monday.plusDays(2));
        assertThat(attemptedKeys).hasSize(2);
        seed(106, "DATABASE", "new-case");
        service.reserve(1, monday.plusWeeks(1));
        String token = jdbc.queryForObject("select unsubscribe_token from mail_subscription", String.class);
        service.unsubscribe(UUID.fromString(token));
        service.deliver(1, monday.plusWeeks(1));
        assertThat(service.preferences(1).enabled()).isFalse();
        assertThat(attemptedKeys).hasSize(2);
    }

    @Test void oldCountsKeepWeekdaysAndReserveOnlyOneEligibleGuide() {
        service.save(1, new MailPreferences(true, List.of(1, 0, 1, 0, 0, 0, 0), Set.of(Subject.DATABASE)));
        jdbc.update("update mail_subscription set weekday_counts='3,0,2,0,0,0,0', next_date=?", monday);
        seed(101, "DATABASE", "lock");
        seed(102, "DATABASE", "cache");
        assertThat(service.preferences(1).counts()).containsExactly(1, 0, 1, 0, 0, 0, 0);

        service.reserve(1, monday);
        assertThat(jdbc.queryForList("select exercise_id from mail_guide_history", Long.class)).hasSize(1);
        assertThat(jdbc.queryForObject("select next_date from mail_subscription", LocalDate.class))
                .isEqualTo(monday.plusDays(2));
    }

    @Test void previouslyReservedMultiGuideMailIsRetiredWithoutReusingItsHistory() {
        service.save(1, new MailPreferences(true, List.of(1, 0, 1, 0, 0, 0, 0), Set.of(Subject.DATABASE)));
        jdbc.update("""
                update mail_subscription set last_prepared=?, next_date=?, pending_key='legacy-key',
                  pending_payload='legacy-mail', pending_provider='resend', claimed=false
                """, monday, monday.plusDays(2));
        jdbc.update("insert into mail_guide_history values (1,101,'lock',?)", monday);
        jdbc.update("insert into mail_guide_history values (1,102,'cache',?)", monday);

        assertThat(service.due(monday, 0)).containsExactly(1L);
        service.deliver(1, monday);
        assertThat(attemptedKeys).isEmpty();
        assertThat(service.due(monday, 0)).isEmpty();
        assertThat(jdbc.queryForList("select exercise_id from mail_guide_history", Long.class)).containsExactlyInAnyOrder(101L, 102L);
    }

    @Test void sesOnlyRetriesExplicitThrottleAndKeepsUnknownDeliveryClaimed() {
        var fakeSes = new GuideMailer("", "dcba@example.com", "https://example.com", "ap-northeast-2") {
            @Override int send(String key, String payload) throws java.io.IOException {
                attemptedKeys.add(key);
                if (attemptedKeys.size() == 1) return 429;
                throw new java.io.IOException("unknown acceptance");
            }
        };
        service = new GuideSubscriptions(jdbc, em, fakeSes, true, tx.getTransactionManager());
        var prefs = new MailPreferences(true, Collections.nCopies(7, 1), Set.of(Subject.DATABASE));
        service.save(1, prefs);
        seed(1, "DATABASE", "latency");
        jdbc.update("update mail_subscription set next_date=?", monday);
        service.reserve(1, monday);
        service.deliver(1, monday);
        assertThat(service.due(monday, 0)).containsExactly(1L);
        service.deliver(1, monday);
        service.deliver(1, monday);
        assertThat(service.due(monday, 0)).isEmpty();
        assertThat(attemptedKeys).hasSize(2);
    }

    @Test void scheduleValidationAndChangedAddressStopDelivery() {
        var prefs = new MailPreferences(true, List.of(0, 0, 2, 0, 0, 0, 0), Set.of(Subject.DATABASE));
        assertThat(prefs.nextOnOrAfter(monday)).isEqualTo(monday.plusDays(2));
        assertThatThrownBy(() -> new MailPreferences(true, Collections.nCopies(7, 0), Set.of(Subject.DATABASE)))
                .isInstanceOf(IllegalArgumentException.class);
        service.save(1, prefs);
        seed(201, "DATABASE", "cache");
        LocalDate wednesday = monday.plusDays(2);
        jdbc.update("update mail_subscription set next_date=?", wednesday);
        service.reserve(1, wednesday);
        user.connectGoogle("subject", "changed@example.com");
        service.deliver(1, wednesday);
        assertThat(service.preferences(1).enabled()).isFalse();
        assertThat(attemptedKeys).isEmpty();
    }
}
