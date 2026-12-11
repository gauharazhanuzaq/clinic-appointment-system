package kz.clinic.schedule.event;

import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import kz.clinic.common.event.EventTypes;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.data.domain.PageRequest;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.TimeUnit;

/**
 * Transactional outbox, read side: sends PENDING rows to the {@code schedule-events} topic.
 * Same rules as the outbox of Appointment Service: at-least-once, the schedule id is the Kafka key (per-schedule order),
 * a failing event blocks later events of the same schedule, and after {@code clinic.outbox.max-attempts}
 * failed sends the row becomes DEAD (visible in the {@code schedule.outbox.dead.events} gauge).
 * Switched off with {@code clinic.outbox.enabled=false} (tests).
 */
@Component
@ConditionalOnProperty(name = "clinic.outbox.enabled", havingValue = "true", matchIfMissing = true)
public class OutboxRelay {

    private static final Logger log = LoggerFactory.getLogger(OutboxRelay.class);

    private final OutboxRepository repo;
    private final KafkaTemplate<String, String> kafka;
    private final Clock clock;
    private final int batchSize;
    private final int maxAttempts;

    public OutboxRelay(OutboxRepository repo, KafkaTemplate<String, String> kafka, Clock clock, MeterRegistry meters,
                       @Value("${clinic.outbox.batch-size:50}") int batchSize,
                       @Value("${clinic.outbox.max-attempts:5}") int maxAttempts) {
        this.repo = repo;
        this.kafka = kafka;
        this.clock = clock;
        this.batchSize = batchSize;
        this.maxAttempts = maxAttempts;
        Gauge.builder("schedule.outbox.dead.events", repo, r -> r.countByStatus(OutboxStatus.DEAD))
                .description("Outbox events that could not be published and need manual attention")
                .register(meters);
        Gauge.builder("schedule.outbox.pending.events", repo, r -> r.countByStatus(OutboxStatus.PENDING))
                .description("Outbox events waiting to be published")
                .register(meters);
    }

    @Scheduled(fixedDelayString = "${clinic.outbox.poll-interval-ms:1000}")
    public void poll() {
        try {
            relayOnce();
        } catch (RuntimeException e) {
            log.error("Outbox relay poll failed", e);
        }
    }

    /** One pass over the due rows. Returns how many events were sent. Public so tests can drive it. */
    public int relayOnce() {
        LocalDateTime now = LocalDateTime.now(clock);
        List<OutboxEvent> due = repo.findByStatusAndNextAttemptAtLessThanEqualOrderByIdAsc(
                OutboxStatus.PENDING, now, PageRequest.of(0, batchSize));
        Set<Long> blocked = new HashSet<>();
        int sent = 0;
        for (OutboxEvent event : due) {
            if (blocked.contains(event.getAggregateId())) {
                continue;
            }
            try {
                kafka.send(EventTypes.SCHEDULE_EVENTS_TOPIC, String.valueOf(event.getAggregateId()), event.getPayload())
                        .get(15, TimeUnit.SECONDS);
                event.markSent(LocalDateTime.now(clock));
                repo.save(event);
                sent++;
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return sent;
            } catch (Exception e) {
                blocked.add(event.getAggregateId());
                String error = e.getClass().getSimpleName() + ": " + e.getMessage();
                event.registerFailure(error, maxAttempts, LocalDateTime.now(clock));
                repo.save(event);
                if (event.getStatus() == OutboxStatus.DEAD) {
                    log.error("Outbox event {} ({}) is DEAD after {} attempts: {}",
                            event.getEventId(), event.getEventType(), event.getAttempts(), error);
                } else {
                    log.warn("Sending outbox event {} failed (attempt {}), will retry: {}",
                            event.getEventId(), event.getAttempts(), error);
                }
            }
        }
        return sent;
    }
}
