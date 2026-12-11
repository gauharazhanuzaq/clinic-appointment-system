package kz.clinic.appointment.service;

import kz.clinic.appointment.PostgresKafkaIntegrationTest;
import kz.clinic.appointment.client.IdentityClient;
import kz.clinic.appointment.client.ScheduleClient;
import kz.clinic.appointment.domain.Appointment;
import kz.clinic.appointment.domain.AppointmentRepository;
import kz.clinic.appointment.domain.AppointmentStatus;
import kz.clinic.appointment.event.InvalidEventException;
import kz.clinic.appointment.event.OutboxEvent;
import kz.clinic.appointment.event.OutboxRepository;
import kz.clinic.appointment.event.ScheduleEventConsumer;
import kz.clinic.common.event.EventTypes;
import kz.clinic.common.event.ScheduleEvent;
import org.apache.kafka.clients.consumer.Consumer;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.consumer.KafkaConsumer;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.context.ImportTestcontainers;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import tools.jackson.databind.json.JsonMapper;

import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;

import static kz.clinic.appointment.TestData.DOCTOR;
import static kz.clinic.appointment.TestData.PATIENT;
import static kz.clinic.appointment.TestData.inDays;
import static kz.clinic.appointment.TestData.now;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.awaitility.Awaitility.await;

/**
 * Compensation for a withdrawn schedule: the {@code ScheduleCancelled} event from Schedule Service cancels the booked
 * appointments and queues {@code AppointmentCancelled} for Notification Service. Also the failure path: a malformed
 * message goes to {@code schedule-events.DLT}. PostgreSQL and Kafka run in Testcontainers.
 */
@SpringBootTest
@ImportTestcontainers(PostgresKafkaIntegrationTest.Containers.class)
@ActiveProfiles("test")
class ScheduleWithdrawnTest extends PostgresKafkaIntegrationTest {

    @Autowired ScheduleEventConsumer consumer;
    @Autowired AppointmentRepository appointments;
    @Autowired OutboxRepository outbox;
    @Autowired JsonMapper json;
    @Autowired KafkaTemplate<String, String> kafka;

    @MockitoBean IdentityClient identity;
    @MockitoBean ScheduleClient schedule;

    @BeforeEach
    void clean() {
        outbox.deleteAll();
        appointments.deleteAll();
    }

    // ---------------------------------------------------------------- the happy path of the compensation

    @Test
    void cancelsOnlyTheAppointmentsListedInTheEventAndQueuesAppointmentCancelled() {
        Appointment pending = booked(701L, false);
        Appointment confirmed = booked(702L, true);
        Appointment otherSchedule = booked(703L, false);     // not part of the withdrawn schedule

        int cancelled = consumer.handle(event("evt-1", "Doctor is ill",
                new ScheduleEvent.Reservation(701L, pending.getId()),
                new ScheduleEvent.Reservation(702L, confirmed.getId())));

        assertThat(cancelled).isEqualTo(2);
        assertCancelled(pending.getId(), "SCHEDULE_CANCELLED: Doctor is ill");
        assertCancelled(confirmed.getId(), "SCHEDULE_CANCELLED: Doctor is ill");
        assertThat(appointments.findById(otherSchedule.getId()).orElseThrow().getStatus())
                .isEqualTo(AppointmentStatus.PENDING);

        // one AppointmentCancelled per cancelled appointment, none for the untouched one
        assertThat(cancelledEventsOf(pending.getId())).hasSize(1);
        assertThat(cancelledEventsOf(confirmed.getId())).hasSize(1);
        assertThat(cancelledEventsOf(otherSchedule.getId())).isEmpty();
        assertThat(cancelledEventsOf(pending.getId()).get(0).getPayload())
                .contains("\"cancellationReason\":\"SCHEDULE_CANCELLED: Doctor is ill\"");
    }

    @Test
    void theReasonIsOptional() {
        Appointment a = booked(711L, false);

        consumer.handle(event("evt-2", null, new ScheduleEvent.Reservation(711L, a.getId())));

        assertCancelled(a.getId(), "SCHEDULE_CANCELLED");
    }

    @Test
    void repeatingTheSameEventChangesNothingAndDoesNotEmitASecondNotification() {
        Appointment a = booked(721L, false);
        String message = event("evt-3", "Room closed", new ScheduleEvent.Reservation(721L, a.getId()));

        assertThat(consumer.handle(message)).isEqualTo(1);
        assertThat(consumer.handle(message)).isZero();   // Kafka delivered it twice

        assertThat(cancelledEventsOf(a.getId())).hasSize(1);
    }

    @Test
    void anAppointmentThatMovedToAnotherSlotOrWasAlreadyCancelledIsLeftAlone() {
        Appointment moved = booked(731L, false);
        Appointment alreadyCancelled = booked(732L, false);
        alreadyCancelled.cancel("PATIENT_CANCELLED", true, now());
        appointments.save(alreadyCancelled);

        // the event says "slot 999 of this appointment", but the appointment holds slot 731 now
        int cancelled = consumer.handle(event("evt-4", null,
                new ScheduleEvent.Reservation(999L, moved.getId()),
                new ScheduleEvent.Reservation(732L, alreadyCancelled.getId()),
                new ScheduleEvent.Reservation(733L, 123456789L)));   // unknown appointment

        assertThat(cancelled).isZero();
        assertThat(appointments.findById(moved.getId()).orElseThrow().getStatus()).isEqualTo(AppointmentStatus.PENDING);
        assertThat(outbox.findByAggregateIdOrderByIdAsc(alreadyCancelled.getId())).isEmpty();
    }

    // ---------------------------------------------------------------- invalid messages

    @Test
    void unusableMessagesAreRejectedAsInvalidEvents() {
        assertThatThrownBy(() -> consumer.handle("{not json")).isInstanceOf(InvalidEventException.class);
        assertThatThrownBy(() -> consumer.handle("")).isInstanceOf(InvalidEventException.class);
        assertThatThrownBy(() -> consumer.handle("{\"eventId\":\"e\",\"eventType\":\"SomethingElse\",\"scheduleId\":1,\"reservations\":[]}"))
                .isInstanceOf(InvalidEventException.class).hasMessageContaining("Unknown eventType");
        assertThatThrownBy(() -> consumer.handle("{\"eventId\":\"e\",\"eventType\":\"ScheduleCancelled\",\"scheduleId\":1}"))
                .isInstanceOf(InvalidEventException.class);
        assertThatThrownBy(() -> consumer.handle("{\"eventId\":\"e\",\"eventType\":\"ScheduleCancelled\",\"scheduleId\":1,"
                + "\"reservations\":[{\"slotId\":5}]}"))
                .isInstanceOf(InvalidEventException.class);
    }

    // ---------------------------------------------------------------- through the real broker

    @Test
    void aScheduleCancelledMessageOnKafkaCancelsTheAppointment() throws Exception {
        Appointment a = booked(741L, false);

        kafka.send(EventTypes.SCHEDULE_EVENTS_TOPIC, "55",
                event("evt-5", "Doctor is ill", new ScheduleEvent.Reservation(741L, a.getId()))).get();

        await().atMost(Duration.ofSeconds(30)).pollInterval(Duration.ofMillis(300)).untilAsserted(() ->
                assertThat(appointments.findById(a.getId()).orElseThrow().getStatus()).isEqualTo(AppointmentStatus.CANCELLED));
        assertThat(cancelledEventsOf(a.getId())).hasSize(1);
    }

    @Test
    void aMalformedMessageGoesToTheDeadLetterTopic() throws Exception {
        String poison = "{this is not json " + System.nanoTime();

        kafka.send(EventTypes.SCHEDULE_EVENTS_TOPIC, "56", poison).get();

        List<String> deadLetters = new ArrayList<>();
        try (Consumer<String, String> reader = new KafkaConsumer<>(readerProps())) {
            reader.subscribe(List.of(EventTypes.SCHEDULE_EVENTS_TOPIC + ".DLT"));
            await().atMost(Duration.ofSeconds(30)).pollInterval(Duration.ofMillis(300)).pollInSameThread().until(() -> {
                for (ConsumerRecord<String, String> r : reader.poll(Duration.ofMillis(500))) {
                    deadLetters.add(r.value());
                }
                return deadLetters.contains(poison);
            });
        }
        assertThat(deadLetters).contains(poison);
    }

    // ---------------------------------------------------------------- helpers

    private Appointment booked(Long slotId, boolean confirm) {
        LocalDateTime start = inDays(3).plusMinutes(slotId % 60);
        Appointment a = Appointment.reserving(PATIENT, DOCTOR, slotId, start, now());
        a.markPending(now());
        if (confirm) {
            a.confirm(now());
        }
        return appointments.save(a);
    }

    private String event(String eventId, String reason, ScheduleEvent.Reservation... reservations) {
        return json.writeValueAsString(new ScheduleEvent(eventId, EventTypes.SCHEDULE_CANCELLED, now(), 55L, DOCTOR,
                LocalDate.now().plusDays(3), reason, List.of(reservations)));
    }

    private void assertCancelled(Long id, String reason) {
        Appointment a = appointments.findById(id).orElseThrow();
        assertThat(a.getStatus()).isEqualTo(AppointmentStatus.CANCELLED);
        assertThat(a.getCancellationReason()).isEqualTo(reason);
        assertThat(a.isSlotReleasePending()).as("the slot no longer exists, nothing to release").isFalse();
    }

    private List<OutboxEvent> cancelledEventsOf(Long appointmentId) {
        return outbox.findByAggregateIdOrderByIdAsc(appointmentId).stream()
                .filter(e -> EventTypes.APPOINTMENT_CANCELLED.equals(e.getEventType()))
                .toList();
    }

    private static Properties readerProps() {
        Properties props = new Properties();
        props.put(ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG, PostgresKafkaIntegrationTest.Containers.KAFKA.getBootstrapServers());
        props.put(ConsumerConfig.GROUP_ID_CONFIG, "schedule-dlt-test-" + System.nanoTime());
        props.put(ConsumerConfig.AUTO_OFFSET_RESET_CONFIG, "earliest");
        props.put(ConsumerConfig.KEY_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class.getName());
        props.put(ConsumerConfig.VALUE_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class.getName());
        return props;
    }
}
