package kingrangE.DCBA.mail;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;

import java.time.LocalDate;
import java.time.ZonedDateTime;

@Configuration
@EnableScheduling
@RequiredArgsConstructor
@Slf4j
class MailSchedule {
    private final GuideMailer mailer;
    private final GuideSubscriptions subscriptions;

    @Scheduled(cron = "0 */5 9-23 * * *", zone = "Asia/Seoul")
    public void sendDue() {
        if (!mailer.configured()) return;
        LocalDate today = ZonedDateTime.now(GuideSubscriptions.SEOUL).toLocalDate();
        long after = 0;
        while (true) {
            var batch = subscriptions.due(today, after);
            if (batch.isEmpty()) return;
            for (long id : batch) {
                if (Thread.currentThread().isInterrupted() || !today.equals(LocalDate.now(GuideSubscriptions.SEOUL))) return;
                try {
                    subscriptions.reserve(id, today);
                    subscriptions.deliver(id, today);
                } catch (RuntimeException e) {
                    // Some JDBC exceptions include statement parameters. Never log addresses, tokens or mail bodies.
                    log.error("Guide mail processing failed for user {} ({})", id, e.getClass().getSimpleName());
                }
            }
            after = batch.getLast();
        }
    }
}
