package kingrangE.DCBA.service;

import static kingrangE.DCBA.service.OrderLatencyCase.*;

import java.sql.Types;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.regex.Pattern;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
@ConditionalOnProperty(name = "dcba.database.postgres", havingValue = "true")
public class PracticeService {
    private static final Pattern CAMPAIGN = Pattern.compile("[a-z0-9][a-z0-9_-]{0,31}");
    private static final String OWNED_ATTEMPT = " WHERE session_key = :owner AND case_version = :version";
    private final JdbcClient db;

    public PracticeService(JdbcClient db) {
        this.db = db;
    }

    @Transactional
    public Progress visit(UUID owner, String campaign) {
        owned("""
                INSERT INTO practice_landing (session_key, case_version, campaign)
                VALUES (:owner, :version, :campaign) ON CONFLICT DO NOTHING
                """, owner).param("campaign", campaign(campaign)).update();
        return progress(find(owner, false).orElse(null));
    }

    @Transactional
    public Progress start(UUID owner, String campaign, String initialHypothesis) {
        if (initialHypothesis != null && DESCRIPTION.hypotheses().stream().noneMatch(option -> option.id().equals(initialHypothesis))) {
            throw new IllegalArgumentException("목록에 있는 초기 가설을 골라 주세요.");
        }
        owned("""
                INSERT INTO practice_attempt (id, session_key, case_version, campaign, initial_hypothesis)
                SELECT :id, session_key, case_version, campaign, :initial FROM practice_landing
                WHERE session_key = :owner AND case_version = :version AND campaign = :campaign
                ON CONFLICT (session_key, case_version) DO NOTHING
                """, owner).param("id", UUID.randomUUID()).param("campaign", campaign(campaign))
                .param("initial", initialHypothesis, Types.VARCHAR).update();
        return progress(requireAttempt(owner));
    }

    @Transactional
    public Progress open(UUID owner, String clueId) {
        int index = 0;
        while (index < EVIDENCE.size() && !EVIDENCE.get(index).id().equals(clueId)) index++;
        if (index == EVIDENCE.size()) throw new IllegalArgumentException("확인할 단서를 선택해 주세요.");

        var attempt = requireAttempt(owner);
        int bit = 1 << index;
        if ((attempt.clues() & bit) == 0) {
            if (attempt.answer() != null) throw conflict("제출한 뒤에는 새 단서를 열 수 없어요.");
            if (Integer.bitCount(attempt.clues()) >= CLUE_LIMIT) throw conflict("단서는 두 개까지 열 수 있어요.");
            owned("UPDATE practice_attempt SET clues = :clues" + OWNED_ATTEMPT, owner)
                    .param("clues", attempt.clues() | bit).update();
        }
        return progress(requireAttempt(owner));
    }

    @Transactional
    public Progress submit(UUID owner, Answer input) {
        var answer = new Answer(required(input.hypothesis()), required(input.nextAction()), required(input.recovery()));
        var attempt = requireAttempt(owner);
        if (attempt.answer() == null) {
            owned("""
                    UPDATE practice_attempt SET hypothesis = :hypothesis, next_action = :next,
                    recovery = :recovery, submitted_at = clock_timestamp()
                    """ + OWNED_ATTEMPT, owner)
                    .param("hypothesis", answer.hypothesis()).param("next", answer.nextAction())
                    .param("recovery", answer.recovery()).update();
        }
        return progress(requireAttempt(owner));
    }

    @Transactional
    public Progress debrief(UUID owner) {
        var attempt = requireAttempt(owner);
        if (attempt.answer() == null) throw conflict("답안을 제출하면 해설을 볼 수 있어요.");
        if (!attempt.debriefViewed()) {
            owned("UPDATE practice_attempt SET debrief_at = clock_timestamp()" + OWNED_ATTEMPT, owner).update();
        }
        return progress(requireAttempt(owner));
    }

    @Transactional
    public Progress interest(UUID owner) {
        var attempt = requireDebrief(owner);
        if (!attempt.interested()) {
            owned("UPDATE practice_attempt SET interested_at = clock_timestamp()" + OWNED_ATTEMPT, owner).update();
        }
        return progress(requireAttempt(owner));
    }

    @Transactional
    public Progress opinion(UUID owner, String input) {
        String message = "의견을 1자 이상 280자 이하로 입력해 주세요.";
        String opinion = normalized(input, 280, message);
        if (opinion.isEmpty()) throw new IllegalArgumentException(message);

        var attempt = requireDebrief(owner);
        db.sql("""
                INSERT INTO practice_opinion (attempt_id, opinion) VALUES (:id, :opinion)
                ON CONFLICT (attempt_id) DO NOTHING
                """).param("id", attempt.id()).param("opinion", opinion).update();
        return progress(requireAttempt(owner));
    }

    private Attempt requireDebrief(UUID owner) {
        var attempt = requireAttempt(owner);
        if (!attempt.debriefViewed()) throw conflict("해설을 본 뒤에 남길 수 있어요.");
        return attempt;
    }

    private JdbcClient.StatementSpec owned(String sql, UUID owner) {
        return db.sql(sql).param("owner", owner).param("version", VERSION);
    }

    private Optional<Attempt> find(UUID owner, boolean lock) {
        return owned("""
                SELECT id, clues, initial_hypothesis, hypothesis, next_action, recovery, debrief_at, interested_at,
                    EXISTS (SELECT 1 FROM practice_opinion WHERE attempt_id = a.id) AS opinion_submitted
                FROM practice_attempt a
                """ + OWNED_ATTEMPT + (lock ? " FOR UPDATE" : ""), owner)
                .query((row, number) -> {
                    String hypothesis = row.getString("hypothesis");
                    Answer answer = hypothesis == null ? null
                            : new Answer(hypothesis, row.getString("next_action"), row.getString("recovery"));
                    return new Attempt(row.getObject("id", UUID.class), row.getInt("clues"), row.getString("initial_hypothesis"), answer,
                            row.getObject("debrief_at") != null, row.getObject("interested_at") != null,
                            row.getBoolean("opinion_submitted"));
                }).optional();
    }

    private Attempt requireAttempt(UUID owner) {
        return find(owner, true).orElseThrow(() -> conflict("사례를 먼저 시작해 주세요."));
    }

    private Progress progress(Attempt attempt) {
        int mask = attempt == null ? 0 : attempt.clues();
        List<Clue> clues = new ArrayList<>();
        for (int i = 0; i < EVIDENCE.size(); i++) {
            var item = EVIDENCE.get(i);
            clues.add(new Clue(item.id(), item.title(), (mask & (1 << i)) != 0 ? item.detail() : null));
        }
        Answer answer = attempt == null ? null : attempt.answer();
        return new Progress(DESCRIPTION, attempt != null, CLUE_LIMIT - Integer.bitCount(mask), clues,
                attempt == null ? null : attempt.initialHypothesis(), answer,
                answer == null ? null : DEBRIEF, attempt != null && attempt.debriefViewed(),
                attempt != null && attempt.interested(), attempt != null && attempt.opinionSubmitted());
    }

    private static String campaign(String value) {
        return value != null && CAMPAIGN.matcher(value).matches() ? value : "";
    }

    private static String required(String value) {
        String message = "답안 세 항목을 각각 1자 이상 800자 이하로 입력해 주세요.";
        String text = normalized(value, 800, message);
        if (text.isEmpty()) throw new IllegalArgumentException(message);
        return text;
    }

    private static String normalized(String value, int max, String message) {
        if (value == null) return "";
        String text = value.strip();
        if (value.length() > max || value.indexOf(0) >= 0) throw new IllegalArgumentException(message);
        return text;
    }

    private static ResponseStatusException conflict(String message) {
        return new ResponseStatusException(HttpStatus.CONFLICT, message);
    }

    private record Attempt(UUID id, int clues, String initialHypothesis, Answer answer, boolean debriefViewed,
                           boolean interested, boolean opinionSubmitted) {}
    public record Answer(String hypothesis, String nextAction, String recovery) {}
    public record Clue(String id, String title, String detail) {}
    public record Hypothesis(String id, String label) {}
    public record CaseDescription(String version, String title, int minutes, int clueLimit,
                                  String introduction, String situation, List<Hypothesis> hypotheses) {}
    public record Explanation(String title, String detail) {}
    public record Progress(CaseDescription scenario, boolean started, int remainingClues, List<Clue> clues,
                           String initialHypothesis, Answer answer,
                           List<Explanation> debrief, boolean debriefViewed, boolean interested, boolean opinionSubmitted) {}
}
