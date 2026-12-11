package kz.clinic.appointment.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Duration;

/**
 * Periodic jobs that keep the saga consistent. Safe to run on several instances at once: every change is guarded by
 * optimistic locking or is idempotent (release), so the worst case is wasted work.
 */
@Component
public class AppointmentMaintenance {

    private static final Logger log = LoggerFactory.getLogger(AppointmentMaintenance.class);

    /** See {@link AppointmentService#retryPendingReleases(Duration)}. */
    private static final Duration RELEASE_MIN_AGE = Duration.ofSeconds(15);

    private final AppointmentService service;

    public AppointmentMaintenance(AppointmentService service) {
        this.service = service;
    }

    @Scheduled(fixedDelayString = "${clinic.jobs.interval-ms:30000}", initialDelayString = "${clinic.jobs.interval-ms:30000}")
    public void run() {
        step("fail stale reservations", service::failStaleReservations);
        step("retry slot releases", () -> service.retryPendingReleases(RELEASE_MIN_AGE));
        step("request reminders", service::requestDueReminders);
    }

    private void step(String name, java.util.function.IntSupplier job) {
        try {
            int n = job.getAsInt();
            if (n > 0) {
                log.info("Maintenance '{}': {} appointment(s) handled", name, n);
            }
        } catch (RuntimeException e) {
            log.error("Maintenance step '{}' failed", name, e);
        }
    }
}
