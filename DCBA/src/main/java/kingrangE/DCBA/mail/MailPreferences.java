package kingrangE.DCBA.mail;

import kingrangE.DCBA.domain.Subject;
import java.time.LocalDate;
import java.util.Collections;
import java.util.List;
import java.util.Set;

public record MailPreferences(boolean enabled, List<Integer> counts, Set<Subject> subjects) {
    static final MailPreferences OFF = new MailPreferences(false, Collections.nCopies(7, 0), Set.of());

    public MailPreferences {
        if (counts == null || counts.size() != 7 ||
                counts.stream().anyMatch(n -> n == null || n < 0 || n > 10)) {
            throw new IllegalArgumentException("받을 요일을 월요일부터 일요일 순서로 보내 주세요.");
        }
        if (subjects == null || subjects.stream().anyMatch(s -> s == null) ||
                enabled && (subjects.isEmpty() || counts.stream().allMatch(n -> n == 0))) {
            throw new IllegalArgumentException("받고 싶은 분야와 요일을 하나 이상 골라 주세요.");
        }
        // Positive counts saved by older versions represent selected days.
        counts = counts.stream().map(n -> n == 0 ? 0 : 1).toList();
        subjects = Set.copyOf(subjects);
    }

    boolean receivesOn(LocalDate day) {
        return counts.get(day.getDayOfWeek().getValue() - 1) == 1;
    }

    LocalDate nextOnOrAfter(LocalDate first) {
        if (!enabled) return null;
        LocalDate day = first;
        while (!receivesOn(day)) day = day.plusDays(1);
        return day;
    }
}
