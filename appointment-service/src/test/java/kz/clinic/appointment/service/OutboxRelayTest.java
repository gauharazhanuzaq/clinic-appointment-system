package kz.clinic.appointment.service;

import kz.clinic.appointment.PostgresKafkaIntegrationTest;
import kz.clinic.appointment.client.IdentityClient;
import kz.clinic.appointment.client.ScheduleClient;
import kz.clinic.appointment.domain.Appointment;
import kz.clinic.appointment.domain.AppointmentRepository;
import kz.clinic.appointment.event.OutboxEvent;
import kz.clinic.appointment.event.OutboxRelay;
import kz.clinic.appointment.event.OutboxRepository;
import kz.clinic.appointment.event.OutboxService;
import kz.clinic.appointment.event.OutboxStatus;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.boot.testcontainers.context.ImportTestcontainers;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.LocalDateTime;
import java.util.concurrent.CompletableFuture;

import static kz.clinic.appointment.TestData.DOCTOR;
import static kz.clinic.appointment.TestData.PATIENT;
import static kz.clinic.appointment.TestData.inDays;
import static kz.clinic.appointment.TestData.now;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** application-test.yml sets clinic.outbox.max-attempts=2. */
@SpringBootTest
@ImportTestcontainers(PostgresKafkaIntegrationTest.Containers.class)
@ActiveProfiles("test")
class OutboxRelayTest extends kz.clinic.appointment.PostgresKafkaIntegrationTest {

    private static final String TOPIC = "appointment-events";

    @Autowired OutboxRelay relay;
    @Autowired OutboxService outboxService;
    @Autowired OutboxRepository outbox;
    @Autowired AppointmentRepository appointments;
    @Autowired TransactionTemplate tx;

    @MockitoBean IdentityClient identity;
    @MockitoBean ScheduleClient schedule;
    @MockitoBean KafkaTemplate<String, String> kafka;

    private Appointment appointment;

    @BeforeEach
    void setUp() {
        outbox.deleteAll();
        appointments.deleteAll();
        appointment = appointments.save(Appointment.reserving(PATIENT, DOCTOR, 100L, inDays(3), now()));
    }

    private OutboxEvent enqueue(String type) {
        return tx.execute(s -> outboxService.enqueue(appointment, type, null, null));
    }

    @Test
    void sendsPendingEvents_withAppointmentIdAsKey_andMarksThemSent() {
        when(kafka.send(eq(TOPIC), anyString(), anyString())).thenReturn(CompletableFuture.completedFuture(null));
        OutboxEvent e = enqueue("AppointmentCreated");

        assertThat(relay.relayOnce()).isEqualTo(1);

        verify(kafka).send(TOPIC, String.valueOf(appointment.getId()), e.getPayload());
        OutboxEvent stored = outbox.findById(e.getId()).orElseThrow();
        assertThat(stored.getStatus()).isEqualTo(OutboxStatus.SENT);
        assertThat(relay.relayOnce()).isZero();   // nothing is sent twice
    }

    @Test
    void failedSend_isRetriedLater_thenParkedAsDead_andCanBeRequeued() {
        when(kafka.send(eq(TOPIC), anyString(), anyString()))
                .thenReturn(CompletableFuture.failedFuture(new IllegalStateException("broker down")));
        OutboxEvent e = enqueue("AppointmentCreated");

        relay.relayOnce();   // attempt 1: still PENDING, retry scheduled in the future
        OutboxEvent afterFirst = outbox.findById(e.getId()).orElseThrow();
        assertThat(afterFirst.getStatus()).isEqualTo(OutboxStatus.PENDING);
        assertThat(afterFirst.getAttempts()).isEqualTo(1);
        assertThat(afterFirst.getLastError()).contains("broker down");
        assertThat(relay.relayOnce()).isZero();   // backoff: not due yet

        afterFirst.scheduleNextAttemptAt(now().minusSeconds(1));
        outbox.save(afterFirst);
        relay.relayOnce();   // attempt 2 = max-attempts

        assertThat(outbox.findById(e.getId()).orElseThrow().getStatus()).isEqualTo(OutboxStatus.DEAD);
        assertThat(outboxService.listDead()).hasSize(1);

        // broker is back; an admin requeues the dead event
        when(kafka.send(eq(TOPIC), anyString(), anyString())).thenReturn(CompletableFuture.completedFuture(null));
        outboxService.requeue(e.getId());
        assertThat(relay.relayOnce()).isEqualTo(1);
        assertThat(outbox.findById(e.getId()).orElseThrow().getStatus()).isEqualTo(OutboxStatus.SENT);
    }

    @Test
    void whenOneEventOfAnAppointmentFails_itsLaterEventsWaitSoTheyNeverOvertakeIt() {
        when(kafka.send(eq(TOPIC), anyString(), anyString()))
                .thenReturn(CompletableFuture.failedFuture(new IllegalStateException("broker down")));
        enqueue("AppointmentCreated");
        OutboxEvent second = enqueue("AppointmentCancelled");

        relay.relayOnce();

        verify(kafka, org.mockito.Mockito.times(1)).send(eq(TOPIC), anyString(), anyString());   // 2nd was not even tried
        assertThat(outbox.findById(second.getId()).orElseThrow().getAttempts()).isZero();
        verify(kafka, never()).send(eq(TOPIC), anyString(), eq(second.getPayload()));
    }
}
