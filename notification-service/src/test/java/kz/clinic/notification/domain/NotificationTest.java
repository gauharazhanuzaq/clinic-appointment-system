package kz.clinic.notification.domain;

import kz.clinic.common.error.ConflictException;
import kz.clinic.common.event.EventTypes;
import kz.clinic.notification.TestEvents;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Pure domain tests: the business rules of the Notification aggregate, no Spring, no database. */
class NotificationTest {

    private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 10, 12, 0);

    private Notification booked() {
        return Notification.fromEvent(TestEvents.created("evt-1"), NotificationType.BOOKED, NOW);
    }

    // ---------------------------------------------------------------- creation and text

    @Test
    void newNotificationIsPendingAndCarriesTheEventData() {
        Notification n = booked();

        assertThat(n.getStatus()).isEqualTo(NotificationStatus.PENDING);
        assertThat(n.getEventId()).isEqualTo("evt-1");
        assertThat(n.getPatientId()).isEqualTo(201L);
        assertThat(n.getAttemptCount()).isZero();
        assertThat(n.getMessage()).contains("#101").contains("2026-12-15 10:00");
    }

    @Test
    void cancellationMessageContainsTheReason() {
        Notification n = Notification.fromEvent(
                TestEvents.event("evt-2", EventTypes.APPOINTMENT_CANCELLED, 101L, 201L, 301L, "Doctor is ill", null),
                NotificationType.CANCELLED, NOW);

        assertThat(n.getMessage()).contains("cancelled").contains("Doctor is ill");
    }

    @Test
    void rescheduleMessageContainsBothDates() {
        Notification n = Notification.fromEvent(
                TestEvents.event("evt-3", EventTypes.APPOINTMENT_RESCHEDULED, 101L, 201L, 301L, null,
                        LocalDateTime.of(2026, 12, 14, 9, 30)),
                NotificationType.RESCHEDULED, NOW);

        assertThat(n.getMessage()).contains("2026-12-14 09:30").contains("2026-12-15 10:00");
        assertThat(n.getPreviousAppointmentDate()).isEqualTo(LocalDateTime.of(2026, 12, 14, 9, 30));
    }

    @Test
    void everyEventTypeOfTheContractMapsToANotificationType() {
        assertThat(NotificationType.fromEventType("AppointmentCreated")).contains(NotificationType.BOOKED);
        assertThat(NotificationType.fromEventType("AppointmentConfirmed")).contains(NotificationType.CONFIRMED);
        assertThat(NotificationType.fromEventType("AppointmentCancelled")).contains(NotificationType.CANCELLED);
        assertThat(NotificationType.fromEventType("AppointmentRescheduled")).contains(NotificationType.RESCHEDULED);
        assertThat(NotificationType.fromEventType("ReminderRequested")).contains(NotificationType.REMINDER);
        assertThat(NotificationType.fromEventType("SomethingElse")).isEmpty();
    }

    // ---------------------------------------------------------------- delivery rules

    @Test
    void successfulDeliveryMakesItSentAndRecordsTheAttempt() {
        Notification n = booked();

        n.recordDelivery(true, null, 3, NOW);

        assertThat(n.getStatus()).isEqualTo(NotificationStatus.SENT);
        assertThat(n.getAttemptCount()).isEqualTo(1);
        assertThat(n.getAttempts()).singleElement().satisfies(a -> {
            assertThat(a.getAttemptNo()).isEqualTo(1);
            assertThat(a.isSuccess()).isTrue();
        });
    }

    @Test
    void failedDeliveryKeepsTheReasonAndAllowsARetry() {
        Notification n = booked();

        n.recordDelivery(false, "smtp down", 3, NOW);

        assertThat(n.getStatus()).isEqualTo(NotificationStatus.FAILED);
        assertThat(n.getFailureReason()).isEqualTo("smtp down");
        assertThat(n.canBeRetried(3)).isTrue();

        n.recordDelivery(true, null, 3, NOW.plusMinutes(1));

        assertThat(n.getStatus()).isEqualTo(NotificationStatus.SENT);
        assertThat(n.getFailureReason()).isNull();
        assertThat(n.getAttempts()).extracting(NotificationAttempt::getAttemptNo).containsExactly(1, 2);
    }

    @Test
    void aSentNotificationCannotBeDeliveredAgain() {
        Notification n = booked();
        n.recordDelivery(true, null, 3, NOW);

        assertThatThrownBy(() -> n.recordDelivery(true, null, 3, NOW))
                .isInstanceOf(ConflictException.class)
                .extracting("code").isEqualTo("NOTIFICATION_ALREADY_SENT");
    }

    @Test
    void noMoreAttemptsThanTheLimit() {
        Notification n = booked();
        n.recordDelivery(false, "e1", 2, NOW);
        n.recordDelivery(false, "e2", 2, NOW);

        assertThat(n.canBeRetried(2)).isFalse();
        assertThatThrownBy(() -> n.recordDelivery(true, null, 2, NOW))
                .isInstanceOf(ConflictException.class)
                .extracting("code").isEqualTo("RETRY_LIMIT_REACHED");
        assertThatThrownBy(() -> n.requireRetryable(2))
                .isInstanceOf(ConflictException.class)
                .extracting("code").isEqualTo("RETRY_LIMIT_REACHED");
        assertThat(n.getStatus()).isEqualTo(NotificationStatus.FAILED);
    }

    @Test
    void onlyAFailedNotificationCanBeRetriedByAnAdmin() {
        Notification pending = booked();
        assertThatThrownBy(() -> pending.requireRetryable(3))
                .isInstanceOf(ConflictException.class)
                .extracting("code").isEqualTo("NOTIFICATION_NOT_FAILED");

        Notification failed = booked();
        failed.recordDelivery(false, "boom", 3, NOW);
        failed.requireRetryable(3);   // does not throw
    }

    @Test
    void veryLongErrorsAreTruncated() {
        Notification n = booked();

        n.recordDelivery(false, "x".repeat(2000), 3, NOW);

        assertThat(n.getFailureReason()).hasSize(500);
        assertThat(n.getAttempts().getFirst().getError()).hasSize(500);
    }

    // ---------------------------------------------------------------- read marker

    @Test
    void onlyADeliveredNotificationCanBeRead() {
        Notification n = booked();

        assertThatThrownBy(() -> n.markRead(NOW))
                .isInstanceOf(ConflictException.class)
                .extracting("code").isEqualTo("NOTIFICATION_NOT_SENT");
    }

    @Test
    void markingAsReadIsIdempotent() {
        Notification n = booked();
        n.recordDelivery(true, null, 3, NOW);

        assertThat(n.markRead(NOW.plusMinutes(5))).isTrue();
        assertThat(n.markRead(NOW.plusMinutes(10))).isFalse();
        assertThat(n.getReadAt()).isEqualTo(NOW.plusMinutes(5));
    }
}
