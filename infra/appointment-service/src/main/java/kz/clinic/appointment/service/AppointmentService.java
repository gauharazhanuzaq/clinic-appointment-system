package kz.clinic.appointment.service;

import kz.clinic.appointment.client.IdentityClient;
import kz.clinic.appointment.client.ScheduleClient;
import kz.clinic.appointment.client.SlotAvailability;
import kz.clinic.appointment.config.ClinicProperties;
import kz.clinic.appointment.domain.Appointment;
import kz.clinic.appointment.domain.AppointmentRepository;
import kz.clinic.appointment.domain.AppointmentStatus;
import kz.clinic.appointment.event.EventTypes;
import kz.clinic.appointment.event.OutboxService;
import kz.clinic.common.error.BadRequestException;
import kz.clinic.common.error.ClinicException;
import kz.clinic.common.error.ConflictException;
import kz.clinic.common.error.ForbiddenException;
import kz.clinic.common.error.NotFoundException;
import kz.clinic.common.error.ServiceUnavailableException;
import kz.clinic.common.security.CurrentUser;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Clock;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.function.Supplier;

/**
 * The booking flow and the appointment lifecycle.
 *
 * <h3>Why TransactionTemplate and not @Transactional</h3>
 * Booking, cancelling and rescheduling call Schedule Service over HTTP. A database transaction must never stay open
 * during such a call, so each flow is a sequence of short transactions with the HTTP calls between them.
 * That makes the flows <i>sagas</i>: every step that touches Schedule Service has a compensation.
 *
 * <h3>Book</h3>
 * <pre>
 * check slot, doctor, patient  ->  tx1: save RESERVING  ->  HTTP: reserve slot  ->  tx2: PENDING + AppointmentCreated
 *                                                              |
 *        refused (409/404/400): tx: FAILED, nothing to undo    |
 *        unknown outcome (timeout/5xx): tx: FAILED + slotReleasePending -> background job releases the slot
 * </pre>
 * If the process dies between tx1 and tx2 the row stays RESERVING; {@link #failStaleReservations()} fixes that.
 *
 * <h3>Cancel</h3>
 * tx: CANCELLED + event + slotReleasePending, then HTTP release; on success the flag is cleared, otherwise
 * {@link #retryPendingReleases} retries. The patient is never blocked by a Schedule Service outage.
 *
 * <h3>Reschedule</h3>
 * Schedule Service allows one slot per appointment, so: release old -> reserve new -> tx: move + event.
 * Compensation: if reserving the new slot fails, the old slot is reserved again. If that also fails (somebody took it
 * in between) the appointment is cancelled and the patient is told. A single atomic "move" endpoint in Schedule
 * Service would remove this window (see docs/APPOINTMENT_SERVICE.md).
 *
 * <p>Cancel and reschedule hold a short lease on the appointment, so two sagas never interleave on one appointment.
 */
@Service
public class AppointmentService {

    private static final Logger log = LoggerFactory.getLogger(AppointmentService.class);

    private final AppointmentRepository repo;
    private final OutboxService outbox;
    private final IdentityClient identity;
    private final ScheduleClient schedule;
    private final TransactionTemplate tx;
    private final Clock clock;
    private final ClinicProperties props;

    public AppointmentService(AppointmentRepository repo, OutboxService outbox, IdentityClient identity,
                              ScheduleClient schedule, PlatformTransactionManager txManager, Clock clock,
                              ClinicProperties props) {
        this.repo = repo;
        this.outbox = outbox;
        this.identity = identity;
        this.schedule = schedule;
        this.tx = new TransactionTemplate(txManager);
        this.clock = clock;
        this.props = props;
    }

    // =====================================================================================================
    // Book
    // =====================================================================================================

    public Appointment book(CurrentUser actor, Long slotId, Long requestedPatientId) {
        Long patientId = resolvePatient(actor, requestedPatientId);

        SlotAvailability slot = schedule.availability(slotId);
        requireAvailable(slot);
        identity.requireDoctor(slot.doctorId());
        identity.requirePatient(patientId);

        LocalDateTime now = now();
        Appointment created = inTx(() -> {
            if (repo.existsByPatientIdAndAppointmentDateAndActiveSlotIdIsNotNull(patientId, slot.startAt())) {
                throw new ConflictException("PATIENT_TIME_CONFLICT", "The patient already has an appointment at this time");
            }
            try {
                return repo.saveAndFlush(
                        Appointment.reserving(patientId, slot.doctorId(), slot.slotId(), slot.startAt(), now));
            } catch (DataIntegrityViolationException e) {
                // unique index on active_slot_id: another appointment of ours already holds this slot
                throw new ConflictException("SLOT_ALREADY_BOOKED", "The slot is already booked");
            }
        });

        try {
            schedule.reserve(created.getSlotId(), created.getId());
        } catch (ServiceUnavailableException e) {
            failBooking(created.getId(), true);    // outcome unknown: the slot may be held, release it later
            throw e;
        } catch (ClinicException e) {
            failBooking(created.getId(), false);   // definitely refused: nothing to release
            throw e;
        }

        return inTx(() -> {
            Appointment a = load(created.getId());
            a.markPending(now());
            repo.save(a);
            outbox.enqueue(a, EventTypes.APPOINTMENT_CREATED, null, null);
            return a;
        });
    }

    private void failBooking(Long id, boolean releasePending) {
        try {
            inTx(() -> {
                Appointment a = load(id);
                a.fail(releasePending, now());
                repo.save(a);
                return null;
            });
        } catch (RuntimeException e) {
            // still RESERVING: failStaleReservations() will pick it up
            log.error("Could not mark appointment {} as FAILED", id, e);
        }
    }

    // =====================================================================================================
    // Confirm / complete
    // =====================================================================================================

    public Appointment confirm(CurrentUser actor, Long id) {
        requireDoctorOrAdmin(actor, load(id));
        return inTx(() -> {
            Appointment a = load(id);
            if (a.getStatus() == AppointmentStatus.CONFIRMED) {
                return a;   // idempotent: no second event
            }
            requireStatus(a, AppointmentStatus.PENDING, "confirmed");
            requireNotStarted(a);
            a.confirm(now());
            repo.save(a);
            outbox.enqueue(a, EventTypes.APPOINTMENT_CONFIRMED, null, null);
            return a;
        });
    }

    public Appointment complete(CurrentUser actor, Long id) {
        requireDoctorOrAdmin(actor, load(id));
        return inTx(() -> {
            Appointment a = load(id);
            if (a.getStatus() == AppointmentStatus.COMPLETED) {
                return a;
            }
            requireStatus(a, AppointmentStatus.CONFIRMED, "completed");
            if (a.getAppointmentDate().isAfter(now())) {
                throw new ConflictException("APPOINTMENT_NOT_STARTED", "The appointment has not started yet");
            }
            a.complete(now());
            return repo.save(a);   // no event in the contract for COMPLETED
        });
    }

    // =====================================================================================================
    // Cancel
    // =====================================================================================================

    public Appointment cancel(CurrentUser actor, Long id, String reason) {
        requireParticipant(actor, load(id));
        return withLease(id, () -> {
            Appointment cancelled = inTx(() -> {
                Appointment a = load(id);
                requireModifiable(a, "cancelled");
                requireNotStarted(a);
                a.cancel(reason, true, now());
                repo.save(a);
                outbox.enqueue(a, EventTypes.APPOINTMENT_CANCELLED, reason, null);
                return a;
            });
            try {
                schedule.release(cancelled.getSlotId(), cancelled.getId());
                repo.markSlotReleased(cancelled.getId());
            } catch (ClinicException e) {
                // the cancellation itself is done; retryPendingReleases() frees the slot later
                log.warn("Slot {} of cancelled appointment {} not released yet: {}",
                        cancelled.getSlotId(), cancelled.getId(), e.getMessage());
            }
            return cancelled;
        });
    }

    // =====================================================================================================
    // Reschedule
    // =====================================================================================================

    public Appointment reschedule(CurrentUser actor, Long id, Long newSlotId) {
        requireParticipant(actor, load(id));
        return withLease(id, () -> doReschedule(id, newSlotId));
    }

    private Appointment doReschedule(Long id, Long newSlotId) {
        Appointment a = load(id);
        requireModifiable(a, "rescheduled");
        requireNotStarted(a);
        if (newSlotId.equals(a.getSlotId())) {
            throw new BadRequestException("SAME_SLOT", "The appointment already uses this slot");
        }

        SlotAvailability slot = schedule.availability(newSlotId);
        requireAvailable(slot);
        if (!a.getDoctorId().equals(slot.doctorId())) {
            throw new ConflictException("DIFFERENT_DOCTOR", "Rescheduling is only possible to a slot of the same doctor");
        }
        if (repo.existsByPatientIdAndAppointmentDateAndActiveSlotIdIsNotNullAndIdNot(a.getPatientId(), slot.startAt(), id)) {
            throw new ConflictException("PATIENT_TIME_CONFLICT", "The patient already has an appointment at this time");
        }

        Long oldSlotId = a.getSlotId();
        LocalDateTime oldDate = a.getAppointmentDate();

        // Step 1: free the old slot (Schedule Service allows one slot per appointment).
        try {
            schedule.release(oldSlotId, id);
        } catch (ClinicException e) {
            restoreSlot(oldSlotId, id);   // the release may have been applied even though we got an error
            throw e;
        }

        // Step 2: take the new slot.
        try {
            schedule.reserve(newSlotId, id);
        } catch (ClinicException e) {
            if (e instanceof ServiceUnavailableException) {
                releaseQuietly(newSlotId, id);   // unknown outcome: the new slot may be held by us
            }
            if (restoreSlot(oldSlotId, id)) {
                throw e;   // back to the old slot, appointment unchanged
            }
            loseSlot(id);
            throw new ConflictException("RESCHEDULE_FAILED_SLOT_LOST",
                    "The new slot could not be reserved and the old one was taken by someone else; "
                            + "the appointment was cancelled");
        }

        // Step 3: record the move and tell the world.
        try {
            return inTx(() -> {
                Appointment x = load(id);
                x.moveTo(newSlotId, slot.startAt(), now());
                repo.save(x);
                outbox.enqueue(x, EventTypes.APPOINTMENT_RESCHEDULED, null, oldDate);
                return x;
            });
        } catch (RuntimeException e) {
            releaseQuietly(newSlotId, id);
            restoreSlot(oldSlotId, id);
            throw e;
        }
    }

    /** Re-reserves the old slot after a failed reschedule. Returns false if that was not possible. */
    private boolean restoreSlot(Long slotId, Long appointmentId) {
        try {
            schedule.reserve(slotId, appointmentId);
            return true;
        } catch (ClinicException e) {
            log.warn("Could not restore slot {} for appointment {}: {}", slotId, appointmentId, e.getMessage());
            return false;
        }
    }

    private void releaseQuietly(Long slotId, Long appointmentId) {
        try {
            schedule.release(slotId, appointmentId);
        } catch (ClinicException e) {
            log.warn("Could not release slot {} for appointment {}: {}", slotId, appointmentId, e.getMessage());
        }
    }

    /** The patient has no slot any more: cancel the appointment and notify. */
    private void loseSlot(Long id) {
        try {
            inTx(() -> {
                Appointment a = load(id);
                a.cancel("RESCHEDULE_FAILED_SLOT_LOST", true, now());
                repo.save(a);
                outbox.enqueue(a, EventTypes.APPOINTMENT_CANCELLED, "RESCHEDULE_FAILED_SLOT_LOST", null);
                return null;
            });
            log.error("Appointment {} cancelled: reschedule failed and the old slot was lost", id);
        } catch (RuntimeException e) {
            log.error("Could not cancel appointment {} after a lost slot", id, e);
        }
    }

    // =====================================================================================================
    // Reads
    // =====================================================================================================

    public Appointment get(CurrentUser actor, Long id) {
        Appointment a = load(id);
        requireParticipant(actor, a);
        return a;
    }

    // =====================================================================================================
    // Background maintenance (called by AppointmentMaintenance, also directly by tests)
    // =====================================================================================================

    /** Bookings stuck in RESERVING (the service died mid-saga) are failed; their slot is released by the next job. */
    public int failStaleReservations() {
        LocalDateTime now = now();
        int handled = 0;
        for (Appointment stale : repo.findByStatusAndCreatedAtBefore(
                AppointmentStatus.RESERVING, now.minusMinutes(props.booking().reservingTimeoutMinutes()))) {
            try {
                inTx(() -> {
                    Appointment a = load(stale.getId());
                    if (a.getStatus() == AppointmentStatus.RESERVING) {
                        a.fail(true, now());
                        repo.save(a);
                    }
                    return null;
                });
                handled++;
                log.warn("Appointment {} was stuck in RESERVING and has been failed", stale.getId());
            } catch (RuntimeException e) {
                log.warn("Could not fail stale appointment {}: {}", stale.getId(), e.getMessage());
            }
        }
        return handled;
    }

    /**
     * Releases slots of CANCELLED/FAILED appointments whose release did not go through.
     * Rows younger than {@code minAge} are skipped: for an unknown-outcome reserve the request may still be in
     * flight on the Schedule side, and releasing too early would let it land afterwards.
     */
    public int retryPendingReleases(Duration minAge) {
        int released = 0;
        for (Appointment a : repo.findTop50BySlotReleasePendingTrueAndUpdatedAtBeforeOrderByIdAsc(now().minus(minAge))) {
            try {
                schedule.release(a.getSlotId(), a.getId());
                repo.markSlotReleased(a.getId());
                released++;
            } catch (ClinicException e) {
                log.warn("Retry: slot {} of appointment {} still not released: {}", a.getSlotId(), a.getId(), e.getMessage());
            }
        }
        return released;
    }

    /** Emits ReminderRequested once for each CONFIRMED appointment that starts within the lead time. */
    public int requestDueReminders() {
        LocalDateTime now = now();
        LocalDateTime horizon = now.plusHours(props.booking().reminderLeadHours());
        int requested = 0;
        for (Appointment due : repo.findTop100ByStatusAndReminderRequestedFalseAndAppointmentDateBetweenOrderByAppointmentDateAsc(
                AppointmentStatus.CONFIRMED, now, horizon)) {
            try {
                boolean done = inTx(() -> {
                    Appointment a = load(due.getId());
                    if (a.getStatus() != AppointmentStatus.CONFIRMED || a.isReminderRequested()) {
                        return false;
                    }
                    a.markReminderRequested(now());
                    repo.save(a);
                    outbox.enqueue(a, EventTypes.REMINDER_REQUESTED, null, null);
                    return true;
                });
                if (done) {
                    requested++;
                }
            } catch (RuntimeException e) {
                // e.g. another instance did it first (optimistic lock): fine, nothing to do
                log.debug("Reminder for appointment {} skipped: {}", due.getId(), e.getMessage());
            }
        }
        return requested;
    }

    // =====================================================================================================
    // Helpers
    // =====================================================================================================

    private Long resolvePatient(CurrentUser actor, Long requested) {
        if (actor.hasRole("ADMIN")) {
            if (requested == null) {
                throw new BadRequestException("PATIENT_ID_REQUIRED", "patientId is required when booking on behalf of a patient");
            }
            return requested;
        }
        if (actor.hasRole("PATIENT")) {
            if (requested != null && !requested.equals(actor.id())) {
                throw new ForbiddenException("RESOURCE_NOT_OWNED", "A patient can only book for themselves");
            }
            return actor.id();
        }
        throw new ForbiddenException("ROLE_NOT_ALLOWED", "Only patients or administrators can book appointments");
    }

    /** Patient of the appointment, its doctor, or an admin. */
    private void requireParticipant(CurrentUser actor, Appointment a) {
        if (actor.hasRole("ADMIN")
                || (actor.hasRole("PATIENT") && actor.id().equals(a.getPatientId()))
                || (actor.hasRole("DOCTOR") && actor.id().equals(a.getDoctorId()))) {
            return;
        }
        throw new ForbiddenException("RESOURCE_NOT_OWNED", "You do not have permission to access this appointment");
    }

    /** The appointment's own doctor, or an admin. */
    private void requireDoctorOrAdmin(CurrentUser actor, Appointment a) {
        if (actor.hasRole("ADMIN") || (actor.hasRole("DOCTOR") && actor.id().equals(a.getDoctorId()))) {
            return;
        }
        throw new ForbiddenException("RESOURCE_NOT_OWNED", "Only the appointment's doctor or an administrator can do this");
    }

    private void requireAvailable(SlotAvailability slot) {
        if (slot.available()) {
            return;
        }
        String code = "SLOT_IN_PAST".equals(slot.reason()) ? "SLOT_IN_PAST" : "SLOT_NOT_AVAILABLE";
        throw new ConflictException(code, "The slot " + slot.slotId() + " cannot be booked (" + slot.reason() + ")");
    }

    private void requireStatus(Appointment a, AppointmentStatus expected, String action) {
        if (a.getStatus() != expected) {
            throw new ConflictException("INVALID_STATUS_TRANSITION",
                    "An appointment in status " + a.getStatus() + " cannot be " + action);
        }
    }

    private void requireModifiable(Appointment a, String action) {
        if (!a.getStatus().isModifiable()) {
            throw new ConflictException("INVALID_STATUS_TRANSITION",
                    "An appointment in status " + a.getStatus() + " cannot be " + action);
        }
    }

    private void requireNotStarted(Appointment a) {
        if (!a.getAppointmentDate().isAfter(now())) {
            throw new ConflictException("APPOINTMENT_ALREADY_STARTED", "The appointment has already started");
        }
    }

    private Appointment load(Long id) {
        return repo.findById(id)
                .orElseThrow(() -> new NotFoundException("APPOINTMENT_NOT_FOUND", "Appointment " + id + " not found"));
    }

    private <T> T withLease(Long id, Supplier<T> work) {
        LocalDateTime now = now();
        if (repo.acquireLease(id, now, now.plusSeconds(props.booking().leaseSeconds())) == 0) {
            throw new ConflictException("APPOINTMENT_BUSY", "Another operation on this appointment is in progress");
        }
        try {
            return work.get();
        } finally {
            try {
                repo.releaseLease(id);
            } catch (RuntimeException e) {
                log.warn("Could not release the lease of appointment {}: {}", id, e.getMessage());
            }
        }
    }

    /** Runs {@code work} in one short transaction; a concurrent change of the same row becomes a 409. */
    private <T> T inTx(Supplier<T> work) {
        try {
            return tx.execute(status -> work.get());
        } catch (ObjectOptimisticLockingFailureException e) {
            throw new ConflictException("CONCURRENT_MODIFICATION", "The appointment was changed by someone else, please retry");
        }
    }

    private LocalDateTime now() {
        return LocalDateTime.now(clock);
    }
}
