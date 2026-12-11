package kz.clinic.appointment.event;

/** Values of the {@code eventType} field. Must match docs/event-contracts.md exactly. */
public final class EventTypes {

    public static final String APPOINTMENT_CREATED = "AppointmentCreated";
    public static final String APPOINTMENT_CONFIRMED = "AppointmentConfirmed";
    public static final String APPOINTMENT_CANCELLED = "AppointmentCancelled";
    public static final String APPOINTMENT_RESCHEDULED = "AppointmentRescheduled";
    public static final String REMINDER_REQUESTED = "ReminderRequested";

    private EventTypes() {
    }
}
