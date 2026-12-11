package kz.clinic.notification.domain;

import kz.clinic.common.event.EventTypes;

import java.util.Optional;

/** What the patient is told. One type per Kafka event type of docs/event-contracts.md. */
public enum NotificationType {
    BOOKED(EventTypes.APPOINTMENT_CREATED),
    CONFIRMED(EventTypes.APPOINTMENT_CONFIRMED),
    CANCELLED(EventTypes.APPOINTMENT_CANCELLED),
    RESCHEDULED(EventTypes.APPOINTMENT_RESCHEDULED),
    REMINDER(EventTypes.REMINDER_REQUESTED);

    private final String eventType;

    NotificationType(String eventType) {
        this.eventType = eventType;
    }

    public String eventType() {
        return eventType;
    }

    /** Empty for an event type this service does not know. */
    public static Optional<NotificationType> fromEventType(String eventType) {
        for (NotificationType type : values()) {
            if (type.eventType.equals(eventType)) {
                return Optional.of(type);
            }
        }
        return Optional.empty();
    }
}
