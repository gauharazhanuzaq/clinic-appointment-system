package kz.clinic.notification;

import kz.clinic.common.event.AppointmentEvent;
import kz.clinic.common.event.EventTypes;

import java.time.LocalDateTime;

/** Builders for appointment events used by several tests. */
public final class TestEvents {

    public static final LocalDateTime OCCURRED = LocalDateTime.of(2026, 12, 10, 9, 0);
    public static final LocalDateTime APPOINTMENT_DATE = LocalDateTime.of(2026, 12, 15, 10, 0);

    private TestEvents() {
    }

    public static AppointmentEvent created(String eventId) {
        return event(eventId, EventTypes.APPOINTMENT_CREATED, 101L, 201L, 301L, null, null);
    }

    public static AppointmentEvent event(String eventId, String eventType, Long appointmentId, Long patientId,
                                         Long doctorId, String cancellationReason, LocalDateTime previousDate) {
        return new AppointmentEvent(eventId, eventType, OCCURRED, appointmentId, patientId, doctorId,
                APPOINTMENT_DATE, cancellationReason, previousDate);
    }

    /** The same event as JSON, exactly as Appointment Service publishes it. */
    public static String json(String eventId, String eventType, long appointmentId, long patientId, long doctorId,
                              String extraFields) {
        return """
                {"eventId":"%s","eventType":"%s","occurredAt":"2026-12-10T09:00:00","appointmentId":%d,
                 "patientId":%d,"doctorId":%d,"appointmentDate":"2026-12-15T10:00:00"%s}
                """.formatted(eventId, eventType, appointmentId, patientId, doctorId,
                extraFields == null || extraFields.isBlank() ? "" : "," + extraFields);
    }
}
