package kz.clinic.appointment.event;

import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import kz.clinic.appointment.config.ClinicProperties;
import kz.clinic.appointment.config.KafkaTopicConfig;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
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
 * Transactional outbox, read side: sends PENDING rows to Kafka.
 *
 * <ul>
 *   <li><b>At-least-once.</b> A crash between "Kafka acked" and "row marked SENT" re-sends the event.
 *       Consumers dedupe by {@code eventId} (docs/event-contracts.md, section 7).</li>
 *   <li><b>Per-appointment order.</b> The Kafka key is the appointmentId (same partition), and when one event of an
 *       appointment fails, its later events wait in the same poll so they never overtake it.</li>
 *   <li><b>Dead letters.</b> After {@code clinic.outbox.max-attempts} failed sends a row becomes DEAD, is logged at ERROR,
 *       shows up in the {@code appointment.outbox.dead.events} gauge and can be requeued by an admin.</li>
 * </ul>
 */
@Component
public class OutboxRelay {

    private static final Logger log = LoggerFactory.getLogger(OutboxRelay.class);

    private final OutboxRepository repo;
    private final KafkaTemplate<String, String> kafka;
    private final ClinicProperties props;
    private final Clock clock;

    public OutboxRelay(OutboxRepository repo, KafkaTemplate<String, String> kafka, ClinicProperties props,
                       Clock clock, MeterRegistry meters) {
        this.repo = repo;
        this.kafka = kafka;
        this.props = props;
        this.clock = clock;
        Gauge.builder("appointment.outbox.dead.events", repo, r -> r.countByStatus(OutboxStatus.DEAD))
                .description("Outbox events that could not be published and need manual attention")
                .register(meters);
        Gauge.builder("appointment.outbox.pending.events", repo, r -> r.countByStatus(OutboxStatus.PENDING))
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
                OutboxStatus.PENDING, now, PageRequest.of(0, props.outbox().batchSize()));
        Set<Long> blocked = new HashSet<>();
        int sent = 0;
        for (OutboxEvent event : due) {
            if (blocked.contains(event.getAggregateId())) {
                continue;
            }
            try {
                kafka.send(KafkaTopicConfig.APPOINTMENT_EVENTS, String.valueOf(event.getAggregateId()), event.getPayload())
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
                event.registerFailure(error, props.outbox().maxAttempts(), LocalDateTime.now(clock));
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
