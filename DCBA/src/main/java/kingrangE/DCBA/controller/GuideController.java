package kingrangE.DCBA.controller;

import kingrangE.DCBA.domain.Subject;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;

@RestController
@RequestMapping("/api/guides")
@RequiredArgsConstructor
public class GuideController {
    private final JdbcTemplate jdbc;

    public record Entry(long exerciseId, String title, String summary, Subject subject) {}
    public record Guide(long exerciseId, String title, String summary, String body, Subject subject) {}

    @GetMapping
    public List<Entry> list(@RequestParam(defaultValue = "3") int limit) {
        if (limit < 1 || limit > 50) throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        return jdbc.query("""
            SELECT g.exercise_id, g.title, g.summary, e.subject FROM reviewed_guide g
            JOIN exercise e ON e.id = g.exercise_id ORDER BY g.exercise_id DESC LIMIT ?
            """, (rs, index) -> new Entry(rs.getLong(1), rs.getString(2), rs.getString(3),
                Subject.valueOf(rs.getString(4))), limit);
    }

    @GetMapping("/by-scenario/{key}")
    public Entry findByScenario(@PathVariable String key) {
        return jdbc.query("""
            SELECT g.exercise_id, g.title, g.summary, e.subject FROM reviewed_guide g
            JOIN exercise e ON e.id = g.exercise_id WHERE g.scenario_key = ?
            """, (rs, index) -> new Entry(rs.getLong(1), rs.getString(2), rs.getString(3),
                Subject.valueOf(rs.getString(4))), key)
            .stream().findFirst().orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
    }

    @GetMapping("/{exerciseId}")
    public Guide read(@PathVariable long exerciseId) {
        return jdbc.query("""
            SELECT g.exercise_id, g.title, g.summary, g.body, e.subject FROM reviewed_guide g
            JOIN exercise e ON e.id = g.exercise_id WHERE g.exercise_id = ?
            """, (rs, index) -> new Guide(rs.getLong(1), rs.getString(2), rs.getString(3),
                rs.getString(4), Subject.valueOf(rs.getString(5))), exerciseId)
            .stream().findFirst().orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
    }
}
