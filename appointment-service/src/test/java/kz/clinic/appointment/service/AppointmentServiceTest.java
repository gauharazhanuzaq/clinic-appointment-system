package kz.clinic.appointment.service;

import kz.clinic.appointment.PostgresKafkaIntegrationTest;
import kz.clinic.appointment.client.IdentityClient;
import kz.clinic.appointment.client.ScheduleClient;
import kz.clinic.appointment.domain.Appointment;
import kz.clinic.appointment.domain.AppointmentRepository;
import kz.clinic.appointment.domain.AppointmentStatus;
import kz.clinic.appointment.event.EventTypes;
import kz.clinic.appointment.event.OutboxEvent;
import kz.clinic.appointment.event.OutboxRepository;
import kz.clinic.common.error.ClinicException;
import kz.clinic.common.error.ConflictException;
import kz.clinic.common.error.ForbiddenException;
import kz.clinic.common.error.ServiceUnavailableException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.boot.testcontainers.context.ImportTestcontainers;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;

import static kz.clinic.appointment.TestData.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Real Spring context + PostgreSQL Testcontainer + real Flyway migration; external HTTP clients and Kafka are mocked. */
@SpringBootTest
@ImportTestcontainers(PostgresKafkaIntegrationTest.Containers.class)
@ActiveProfiles("test")
class AppointmentServiceTest extends kz.clinic.appointment.PostgresKafkaIntegrationTest {

    @Autowired AppointmentService service;
    @Autowired AppointmentRepository appointments;
    @Autowired OutboxRepository outbox;

    @MockitoBean IdentityClient identity;
    @MockitoBean ScheduleClient schedule;
    @MockitoBean KafkaTemplate<String, String> kafka;

    private final LocalDateTime start = inDays(3);

    @BeforeEach
    void clean() {
        outbox.deleteAll();
        appointments.deleteAll();
        when(schedule.availability(100L)).thenReturn(free(100L, DOCTOR, start));
        when(schedule.availability(101L)).thenReturn(free(101L, DOCTOR, start.plusHours(1)));
    }

    // ---------------------------------------------------------------- book

    @Test
    void book_createsPendingAppointment_reservesSlot_andQueuesCreatedEvent() {
        Appointment a = service.book(patient(PATIENT), 100L, null);

        assertThat(a.getStatus()).isEqualTo(AppointmentStatus.PENDING);
        assertThat(a.getPatientId()).isEqualTo(PATIENT);
        assertThat(a.getDoctorId()).isEqualTo(DOCTOR);
        assertThat(a.getAppointmentDate()).isEqualTo(start);
        verify(identity).requireDoctor(DOCTOR);
        verify(identity).requirePatient(PATIENT);
        verify(schedule).reserve(100L, a.getId());

        List<OutboxEvent> events = outbox.findByAggregateIdOrderByIdAsc(a.getId());
        assertThat(events).hasSize(1);
        assertThat(events.get(0).getEventType()).isEqualTo(EventTypes.APPOINTMENT_CREATED);
    }

    @Test
    void book_eventPayloadFollowsTheContract() {
        Appointment a = service.book(patient(PATIENT), 100L, null);

        String json = outbox.findByAggregateIdOrderByIdAsc(a.getId()).get(0).getPayload();
        assertThat(json)
                .contains("\"eventType\":\"AppointmentCreated\"")
                .contains("\"appointmentId\":" + a.getId())          // numbers, not strings
                .contains("\"patientId\":" + PATIENT)
                .contains("\"doctorId\":" + DOCTOR)
                .contains("\"appointmentDate\":\"" + start.toString().substring(0, 13))   // ISO, no offset
                .doesNotContain("cancellationReason")
                .doesNotContain("previousAppointmentDate")
                .doesNotContain("Z\"");
    }

    @Test
    void book_patientCannotBookForSomeoneElse() {
        assertThatThrownBy(() -> service.book(patient(PATIENT), 100L, OTHER_PATIENT))
                .isInstanceOf(ForbiddenException.class);
        verify(schedule, never()).reserve(anyLong(), anyLong());
    }

    @Test
    void book_adminMustSendPatientId() {
        assertThatThrownBy(() -> service.book(admin(), 100L, null)).isInstanceOf(ClinicException.class);
        Appointment a = service.book(admin(), 100L, PATIENT);
        assertThat(a.getPatientId()).isEqualTo(PATIENT);
    }

    @Test
    void book_doctorCannotBook() {
        assertThatThrownBy(() -> service.book(doctor(DOCTOR), 100L, null)).isInstanceOf(ForbiddenException.class);
    }

    @Test
    void book_slotAlreadyTaken_isRejectedBeforeAnythingIsSaved() {
        when(schedule.availability(100L)).thenReturn(taken(100L, DOCTOR, start));

        assertThatThrownBy(() -> service.book(patient(PATIENT), 100L, null))
                .isInstanceOf(ConflictException.class)
                .extracting(e -> ((ClinicException) e).getCode()).isEqualTo("SLOT_NOT_AVAILABLE");
        assertThat(appointments.count()).isZero();
    }

    @Test
    void book_reserveRefused_marksFailed_withNothingToRelease() {
        doThrow(new ConflictException("SLOT_ALREADY_RESERVED", "taken")).when(schedule).reserve(eq(100L), anyLong());

        assertThatThrownBy(() -> service.book(patient(PATIENT), 100L, null)).isInstanceOf(ConflictException.class);

        Appointment a = appointments.findAll().get(0);
        assertThat(a.getStatus()).isEqualTo(AppointmentStatus.FAILED);
        assertThat(a.isSlotReleasePending()).isFalse();
        assertThat(a.getActiveSlotId()).isNull();
        assertThat(outbox.count()).isZero();   // no AppointmentCreated for a booking that never happened
    }

    @Test
    void book_scheduleTimesOut_compensatesLater() {
        doThrow(new ServiceUnavailableException("SCHEDULE_UNAVAILABLE", "timeout")).when(schedule).reserve(eq(100L), anyLong());

        assertThatThrownBy(() -> service.book(patient(PATIENT), 100L, null))
                .isInstanceOf(ServiceUnavailableException.class);

        Appointment a = appointments.findAll().get(0);
        assertThat(a.getStatus()).isEqualTo(AppointmentStatus.FAILED);
        assertThat(a.isSlotReleasePending()).isTrue();   // the reserve may have been applied: must release

        // the background job releases it (negative age = "everything is old enough", the real job waits 15 s)
        assertThat(service.retryPendingReleases(Duration.ofSeconds(-5))).isEqualTo(1);
        verify(schedule).release(100L, a.getId());
        assertThat(appointments.findById(a.getId()).orElseThrow().isSlotReleasePending()).isFalse();
    }

    @Test
    void book_releaseRetryKeepsTheFlagWhileScheduleIsDown() {
        doThrow(new ServiceUnavailableException("SCHEDULE_UNAVAILABLE", "down")).when(schedule).reserve(eq(100L), anyLong());
        assertThatThrownBy(() -> service.book(patient(PATIENT), 100L, null)).isInstanceOf(ClinicException.class);
        doThrow(new ServiceUnavailableException("SCHEDULE_UNAVAILABLE", "down")).when(schedule).release(eq(100L), anyLong());

        assertThat(service.retryPendingReleases(Duration.ofSeconds(-5))).isZero();
        assertThat(appointments.findAll().get(0).isSlotReleasePending()).isTrue();   // will be retried
    }

    @Test
    void book_samePatientSameTime_isRejected() {
        when(schedule.availability(200L)).thenReturn(free(200L, OTHER_DOCTOR, start));   // other doctor, same time
        service.book(patient(PATIENT), 100L, null);

        assertThatThrownBy(() -> service.book(patient(PATIENT), 200L, null))
                .isInstanceOf(ConflictException.class)
                .extracting(e -> ((ClinicException) e).getCode()).isEqualTo("PATIENT_TIME_CONFLICT");
        verify(schedule, never()).reserve(eq(200L), anyLong());
    }

    @Test
    void book_sameSlotTwice_secondIsStoppedByOurOwnUniqueIndex() {
        service.book(patient(PATIENT), 100L, null);

        // Schedule Service (mock) still says "available", e.g. a stale answer: our DB must still hold the line.
        assertThatThrownBy(() -> service.book(patient(OTHER_PATIENT), 100L, null))
                .isInstanceOf(ConflictException.class)
                .extracting(e -> ((ClinicException) e).getCode()).isEqualTo("SLOT_ALREADY_BOOKED");
        verify(schedule, times(1)).reserve(eq(100L), anyLong());
    }

    @Test
    void failStaleReservations_failsAStuckBooking_andItsSlotGetsReleased() {
        Appointment stuck = appointments.save(
                Appointment.reserving(PATIENT, DOCTOR, 100L, start, now().minusMinutes(10)));

        assertThat(service.failStaleReservations()).isEqualTo(1);

        Appointment a = appointments.findById(stuck.getId()).orElseThrow();
        assertThat(a.getStatus()).isEqualTo(AppointmentStatus.FAILED);
        assertThat(a.isSlotReleasePending()).isTrue();
    }

    // ---------------------------------------------------------------- confirm

    @Test
    void confirm_onlyTheAppointmentsDoctor_orAdmin() {
        Appointment a = service.book(patient(PATIENT), 100L, null);

        assertThatThrownBy(() -> service.confirm(patient(PATIENT), a.getId())).isInstanceOf(ForbiddenException.class);
        assertThatThrownBy(() -> service.confirm(doctor(OTHER_DOCTOR), a.getId())).isInstanceOf(ForbiddenException.class);

        assertThat(service.confirm(doctor(DOCTOR), a.getId()).getStatus()).isEqualTo(AppointmentStatus.CONFIRMED);
        service.confirm(admin(), a.getId());   // idempotent

        List<String> types = outbox.findByAggregateIdOrderByIdAsc(a.getId()).stream().map(OutboxEvent::getEventType).toList();
        assertThat(types).containsExactly(EventTypes.APPOINTMENT_CREATED, EventTypes.APPOINTMENT_CONFIRMED);
    }

    // ---------------------------------------------------------------- cancel

    @Test
    void cancel_releasesSlot_queuesCancelledEventWithReason() {
        Appointment a = service.book(patient(PATIENT), 100L, null);

        Appointment cancelled = service.cancel(patient(PATIENT), a.getId(), "feeling better");

        assertThat(cancelled.getStatus()).isEqualTo(AppointmentStatus.CANCELLED);
        verify(schedule).release(100L, a.getId());
        Appointment stored = appointments.findById(a.getId()).orElseThrow();
        assertThat(stored.isSlotReleasePending()).isFalse();
        assertThat(stored.getActiveSlotId()).isNull();

        OutboxEvent last = outbox.findByAggregateIdOrderByIdAsc(a.getId()).get(1);
        assertThat(last.getEventType()).isEqualTo(EventTypes.APPOINTMENT_CANCELLED);
        assertThat(last.getPayload()).contains("\"cancellationReason\":\"feeling better\"");
    }

    @Test
    void cancel_stillSucceedsWhenScheduleIsDown_andReleaseIsRetriedLater() {
        Appointment a = service.book(patient(PATIENT), 100L, null);
        doThrow(new ServiceUnavailableException("SCHEDULE_UNAVAILABLE", "down")).when(schedule).release(eq(100L), anyLong());

        Appointment cancelled = service.cancel(patient(PATIENT), a.getId(), null);

        assertThat(cancelled.getStatus()).isEqualTo(AppointmentStatus.CANCELLED);
        assertThat(appointments.findById(a.getId()).orElseThrow().isSlotReleasePending()).isTrue();
    }

    @Test
    void cancel_slotCanBeBookedAgainAfterwards() {
        Appointment a = service.book(patient(PATIENT), 100L, null);
        service.cancel(patient(PATIENT), a.getId(), null);

        Appointment again = service.book(patient(OTHER_PATIENT), 100L, null);
        assertThat(again.getStatus()).isEqualTo(AppointmentStatus.PENDING);
    }

    @Test
    void cancel_strangerIsForbidden_andNothingChanges() {
        Appointment a = service.book(patient(PATIENT), 100L, null);

        assertThatThrownBy(() -> service.cancel(patient(OTHER_PATIENT), a.getId(), null)).isInstanceOf(ForbiddenException.class);
        assertThatThrownBy(() -> service.cancel(doctor(OTHER_DOCTOR), a.getId(), null)).isInstanceOf(ForbiddenException.class);
        assertThat(appointments.findById(a.getId()).orElseThrow().getStatus()).isEqualTo(AppointmentStatus.PENDING);
        verify(schedule, never()).release(anyLong(), anyLong());
    }

    @Test
    void cancel_twice_secondIsAConflict_noSecondEvent() {
        Appointment a = service.book(patient(PATIENT), 100L, null);
        service.cancel(patient(PATIENT), a.getId(), null);

        assertThatThrownBy(() -> service.cancel(patient(PATIENT), a.getId(), null))
                .isInstanceOf(ConflictException.class)
                .extracting(e -> ((ClinicException) e).getCode()).isEqualTo("INVALID_STATUS_TRANSITION");
        assertThat(outbox.findByAggregateIdOrderByIdAsc(a.getId())).hasSize(2);   // Created + Cancelled
    }

    @Test
    void cancel_whileAnotherSagaHoldsTheLease_isBusy() {
        Appointment a = service.book(patient(PATIENT), 100L, null);
        LocalDateTime now = now();
        assertThat(appointments.acquireLease(a.getId(), now, now.plusSeconds(60))).isEqualTo(1);

        assertThatThrownBy(() -> service.cancel(patient(PATIENT), a.getId(), null))
                .isInstanceOf(ConflictException.class)
                .extracting(e -> ((ClinicException) e).getCode()).isEqualTo("APPOINTMENT_BUSY");
    }

    // ---------------------------------------------------------------- reschedule

    @Test
    void reschedule_movesAppointment_releasesOld_reservesNew_andQueuesEventWithPreviousDate() {
        Appointment a = service.book(patient(PATIENT), 100L, null);

        Appointment moved = service.reschedule(patient(PATIENT), a.getId(), 101L);

        assertThat(moved.getSlotId()).isEqualTo(101L);
        assertThat(moved.getAppointmentDate()).isEqualTo(start.plusHours(1));
        assertThat(moved.getStatus()).isEqualTo(AppointmentStatus.PENDING);
        verify(schedule).release(100L, a.getId());
        verify(schedule).reserve(101L, a.getId());

        OutboxEvent last = outbox.findByAggregateIdOrderByIdAsc(a.getId()).get(1);
        assertThat(last.getEventType()).isEqualTo(EventTypes.APPOINTMENT_RESCHEDULED);
        assertThat(last.getPayload()).contains("\"previousAppointmentDate\":\"" + start.toString().substring(0, 13));
    }

    @Test
    void reschedule_newSlotRefused_goesBackToTheOldSlot() {
        Appointment a = service.book(patient(PATIENT), 100L, null);
        doThrow(new ConflictException("SLOT_ALREADY_RESERVED", "taken")).when(schedule).reserve(eq(101L), anyLong());

        assertThatThrownBy(() -> service.reschedule(patient(PATIENT), a.getId(), 101L)).isInstanceOf(ConflictException.class);

        Appointment stored = appointments.findById(a.getId()).orElseThrow();
        assertThat(stored.getSlotId()).isEqualTo(100L);
        assertThat(stored.getStatus()).isEqualTo(AppointmentStatus.PENDING);
        verify(schedule, times(2)).reserve(eq(100L), eq(a.getId()));   // initial booking + compensation
        assertThat(outbox.findByAggregateIdOrderByIdAsc(a.getId())).hasSize(1);   // only Created
    }

    @Test
    void reschedule_newSlotRefusedAndOldSlotLost_cancelsAndNotifies() {
        Appointment a = service.book(patient(PATIENT), 100L, null);
        doThrow(new ConflictException("SLOT_ALREADY_RESERVED", "taken")).when(schedule).reserve(eq(101L), anyLong());
        // the compensation (re-reserving slot 100) fails too: somebody grabbed it in between
        doThrow(new ConflictException("SLOT_ALREADY_RESERVED", "taken")).when(schedule).reserve(eq(100L), anyLong());

        assertThatThrownBy(() -> service.reschedule(patient(PATIENT), a.getId(), 101L))
                .isInstanceOf(ConflictException.class)
                .extracting(e -> ((ClinicException) e).getCode()).isEqualTo("RESCHEDULE_FAILED_SLOT_LOST");

        assertThat(appointments.findById(a.getId()).orElseThrow().getStatus()).isEqualTo(AppointmentStatus.CANCELLED);
        List<String> types = outbox.findByAggregateIdOrderByIdAsc(a.getId()).stream().map(OutboxEvent::getEventType).toList();
        assertThat(types).containsExactly(EventTypes.APPOINTMENT_CREATED, EventTypes.APPOINTMENT_CANCELLED);
    }

    @Test
    void reschedule_toAnotherDoctorsSlot_isRejectedBeforeTouchingSlots() {
        Appointment a = service.book(patient(PATIENT), 100L, null);
        when(schedule.availability(300L)).thenReturn(free(300L, OTHER_DOCTOR, start.plusHours(2)));

        assertThatThrownBy(() -> service.reschedule(patient(PATIENT), a.getId(), 300L))
                .isInstanceOf(ConflictException.class)
                .extracting(e -> ((ClinicException) e).getCode()).isEqualTo("DIFFERENT_DOCTOR");
        verify(schedule, never()).release(anyLong(), anyLong());
    }

    // ---------------------------------------------------------------- reminders

    @Test
    void reminders_areRequestedOnceForConfirmedAppointmentsInsideTheLeadTime() {
        // appointment in 3 days is outside the 24 h window
        Appointment far = service.book(patient(PATIENT), 100L, null);
        service.confirm(doctor(DOCTOR), far.getId());
        assertThat(service.requestDueReminders()).isZero();

        // appointment in ~5 hours is inside it
        LocalDateTime soon = now().plusHours(5).withMinute(0).withSecond(0).withNano(0);
        when(schedule.availability(400L)).thenReturn(free(400L, OTHER_DOCTOR, soon));
        Appointment near = service.book(patient(OTHER_PATIENT), 400L, null);
        assertThat(service.requestDueReminders()).isZero();   // PENDING does not get a reminder
        service.confirm(doctor(OTHER_DOCTOR), near.getId());

        assertThat(service.requestDueReminders()).isEqualTo(1);
        assertThat(service.requestDueReminders()).isZero();   // never twice

        List<String> types = outbox.findByAggregateIdOrderByIdAsc(near.getId()).stream().map(OutboxEvent::getEventType).toList();
        assertThat(types).containsExactly(EventTypes.APPOINTMENT_CREATED, EventTypes.APPOINTMENT_CONFIRMED, EventTypes.REMINDER_REQUESTED);
    }
}
