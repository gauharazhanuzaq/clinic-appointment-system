package kz.clinic.common.event;

/** Values of {@link AppointmentEvent#eventType()}. Must match docs/event-contracts.md exactly. */
public final class EventTypes {

    public static final String APPOINTMENT_CREATED = "AppointmentCreated";
    public static final String APPOINTMENT_CONFIRMED = "AppointmentConfirmed";
    public static final String APPOINTMENT_CANCELLED = "AppointmentCancelled";
    public static final String APPOINTMENT_RESCHEDULED = "AppointmentRescheduled";
    public static final String REMINDER_REQUESTED = "ReminderRequested";

    /** Kafka topic that carries all appointment events. */
    public static final String APPOINTMENT_EVENTS_TOPIC = "appointment-events";

    private EventTypes() {
    }
}
