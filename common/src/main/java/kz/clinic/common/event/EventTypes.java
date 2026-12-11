package kz.clinic.common.event;

/**
 * Event type names and Kafka topic names shared by all services.
 * Values of {@link AppointmentEvent#eventType()} and {@link ScheduleEvent#eventType()};
 * they must match docs/event-contracts.md exactly.
 */
public final class EventTypes {

    public static final String APPOINTMENT_CREATED = "AppointmentCreated";
    public static final String APPOINTMENT_CONFIRMED = "AppointmentConfirmed";
    public static final String APPOINTMENT_CANCELLED = "AppointmentCancelled";
    public static final String APPOINTMENT_RESCHEDULED = "AppointmentRescheduled";
    public static final String REMINDER_REQUESTED = "ReminderRequested";

    /** A doctor's schedule was withdrawn (published by Schedule Service, consumed by Appointment Service). */
    public static final String SCHEDULE_CANCELLED = "ScheduleCancelled";

    /** Kafka topic that carries all appointment events. */
    public static final String APPOINTMENT_EVENTS_TOPIC = "appointment-events";

    /** Kafka topic that carries all schedule events. Key = scheduleId. */
    public static final String SCHEDULE_EVENTS_TOPIC = "schedule-events";

    private EventTypes() {
    }
}
