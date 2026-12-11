package kz.clinic.notification.domain;

/**
 * <pre>
 * PENDING --delivered--> SENT
 *    |                    (final; can only be marked as read)
 *    +--delivery failed--> FAILED --retry (while attempts remain)--> SENT or FAILED
 * </pre>
 */
public enum NotificationStatus {
    PENDING,
    SENT,
    FAILED
}
