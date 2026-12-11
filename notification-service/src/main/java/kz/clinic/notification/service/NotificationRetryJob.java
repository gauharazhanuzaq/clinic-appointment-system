package kz.clinic.notification.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Periodically retries FAILED notifications that still have delivery attempts left. */
@Component
@ConditionalOnProperty(prefix = "clinic.notification.retry", name = "enabled", havingValue = "true", matchIfMissing = true)
public class NotificationRetryJob {

    private static final Logger log = LoggerFactory.getLogger(NotificationRetryJob.class);

    private final NotificationService service;

    public NotificationRetryJob(NotificationService service) {
        this.service = service;
    }

    @Scheduled(fixedDelayString = "${clinic.notification.retry.interval-ms:30000}",
            initialDelayString = "${clinic.notification.retry.interval-ms:30000}")
    public void run() {
        try {
            int retried = service.retryFailed();
            if (retried > 0) {
                log.info("Retry job: {} failed notification(s) retried", retried);
            }
        } catch (RuntimeException e) {
            log.error("Retry job failed", e);
        }
    }
}
