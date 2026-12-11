package kz.clinic.notification.service;

/**
 * The Kafka message can never be processed (malformed JSON, missing field, unknown event type).
 * Retrying is pointless, so the Kafka error handler sends it straight to the dead-letter topic.
 */
public class InvalidEventException extends RuntimeException {

    public InvalidEventException(String message) {
        super(message);
    }

    public InvalidEventException(String message, Throwable cause) {
        super(message, cause);
    }
}
