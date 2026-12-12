package kz.clinic.notification.service;

import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import kz.clinic.common.error.ConflictException;
import kz.clinic.common.error.NotFoundException;
import kz.clinic.common.event.AppointmentEvent;
import kz.clinic.common.event.EventTypes;
import kz.clinic.notification.TestEvents;
import kz.clinic.notification.config.NotificationProperties;
import kz.clinic.notification.delivery.NotificationSender;
import kz.clinic.notification.domain.Notification;
import kz.clinic.notification.domain.NotificationStatus;
import kz.clinic.notification.domain.NotificationType;
import kz.clinic.notification.metrics.NotificationMetrics;
import kz.clinic.notification.repository.NotificationRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/** Application layer with Mockito: repository and sender are mocks, the rules come from the real domain class. */
class NotificationServiceTest {

    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-12-10T04:00:00Z"), ZoneId.of("Asia/Almaty"));

    private NotificationRepository repository;
    private NotificationSender sender;
    private SimpleMeterRegistry registry;
    private NotificationService service;

    @BeforeEach
    void setUp() {
        repository = mock(NotificationRepository.class);
        sender = mock(NotificationSender.class);
        registry = new SimpleMeterRegistry();
        service = new NotificationService(repository, sender, new NotificationMetrics(registry),
                new NotificationProperties("log", 3, null, null), CLOCK);
        when(repository.saveAndFlush(any(Notification.class))).thenAnswer(inv -> inv.getArgument(0));
    }

    private Notification saved() {
        ArgumentCaptor<Notification> captor = ArgumentCaptor.forClass(Notification.class);
        verify(repository).saveAndFlush(captor.capture());
        return captor.getValue();
    }

    private double deliveries(String result) {
        return registry.get("notification.delivery").tag("result", result).counters().stream()
                .mapToDouble(c -> c.count()).sum();
    }

    // ---------------------------------------------------------------- handle

    @Test
    void newEventCreatesANotificationAndDeliversIt() {
        when(repository.existsByEventId("evt-1")).thenReturn(false);

        service.handle(TestEvents.created("evt-1"));

        Notification n = saved();
        verify(sender).send(n);
        assertThat(n.getStatus()).isEqualTo(NotificationStatus.SENT);
        assertThat(n.getType()).isEqualTo(NotificationType.BOOKED);
        assertThat(n.getAttemptCount()).isEqualTo(1);
        assertThat(n.getCreatedAt()).isEqualTo(LocalDateTime.of(2026, 12, 10, 9, 0));   // 04:00Z = 09:00 Almaty
        assertThat(registry.counter("notification.events.processed").count()).isEqualTo(1.0);
        assertThat(deliveries("sent")).isEqualTo(1.0);
    }

    @Test
    void everyEventTypeOfTheContractIsHandled() {
        when(repository.existsByEventId(any())).thenReturn(false);
        LocalDateTime previous = LocalDateTime.of(2026, 12, 14, 9, 0);

        List<AppointmentEvent> events = List.of(
                TestEvents.event("e1", EventTypes.APPOINTMENT_CREATED, 1L, 2L, 3L, null, null),
                TestEvents.event("e2", EventTypes.APPOINTMENT_CONFIRMED, 1L, 2L, 3L, null, null),
                TestEvents.event("e3", EventTypes.APPOINTMENT_CANCELLED, 1L, 2L, 3L, "no reason", null),
                TestEvents.event("e4", EventTypes.APPOINTMENT_RESCHEDULED, 1L, 2L, 3L, null, previous),
                TestEvents.event("e5", EventTypes.REMINDER_REQUESTED, 1L, 2L, 3L, null, null));
        events.forEach(service::handle);

        ArgumentCaptor<Notification> captor = ArgumentCaptor.forClass(Notification.class);
        verify(repository, org.mockito.Mockito.times(5)).saveAndFlush(captor.capture());
        assertThat(captor.getAllValues()).extracting(Notification::getType).containsExactly(
                NotificationType.BOOKED, NotificationType.CONFIRMED, NotificationType.CANCELLED,
                NotificationType.RESCHEDULED, NotificationType.REMINDER);
    }

    @Test
    void duplicateEventChangesNothing() {
        when(repository.existsByEventId("evt-1")).thenReturn(true);

        service.handle(TestEvents.created("evt-1"));

        verify(repository, never()).saveAndFlush(any());
        verifyNoInteractions(sender);
        assertThat(registry.counter("notification.events.duplicates").count()).isEqualTo(1.0);
    }

    @Test
    void failedDeliveryIsStoredAsFailedAndDoesNotFailTheMessage() {
        when(repository.existsByEventId("evt-1")).thenReturn(false);
        doThrow(new IllegalStateException("smtp down")).when(sender).send(any());

        service.handle(TestEvents.created("evt-1"));   // must not throw: the event itself was fine

        Notification n = saved();
        assertThat(n.getStatus()).isEqualTo(NotificationStatus.FAILED);
        assertThat(n.getFailureReason()).contains("smtp down");
        assertThat(n.getAttemptCount()).isEqualTo(1);
        assertThat(deliveries("failed")).isEqualTo(1.0);
    }

    @Test
    void unusableEventsAreRejectedBeforeAnythingIsStored() {
        List<AppointmentEvent> bad = List.of(
                TestEvents.event(" ", EventTypes.APPOINTMENT_CREATED, 1L, 2L, 3L, null, null),
                TestEvents.event("e1", "SomethingElse", 1L, 2L, 3L, null, null),
                TestEvents.event("e2", EventTypes.APPOINTMENT_CREATED, null, 2L, 3L, null, null),
                TestEvents.event("e3", EventTypes.APPOINTMENT_RESCHEDULED, 1L, 2L, 3L, null, null));   // no previous date

        for (AppointmentEvent event : bad) {
            assertThatThrownBy(() -> service.handle(event)).isInstanceOf(InvalidEventException.class);
        }
        assertThatThrownBy(() -> service.handle(null)).isInstanceOf(InvalidEventException.class);
        verifyNoInteractions(repository, sender);
    }

    // ---------------------------------------------------------------- retry

    private Notification failedNotification() {
        Notification n = Notification.fromEvent(TestEvents.created("evt-9"), NotificationType.BOOKED,
                LocalDateTime.of(2026, 12, 10, 8, 0));
        n.recordDelivery(false, "smtp down", 3, LocalDateTime.of(2026, 12, 10, 8, 0));
        return n;
    }

    @Test
    void adminRetryDeliversAFailedNotification() {
        Notification n = failedNotification();
        when(repository.findById(5L)).thenReturn(Optional.of(n));

        Notification result = service.retry(5L);

        verify(sender).send(n);
        assertThat(result.getStatus()).isEqualTo(NotificationStatus.SENT);
        assertThat(result.getAttemptCount()).isEqualTo(2);
    }

    @Test
    void retryOfAnUnknownNotificationIs404() {
        when(repository.findById(5L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.retry(5L)).isInstanceOf(NotFoundException.class);
    }

    @Test
    void retryOfANotificationThatIsNotFailedIs409() {
        Notification sent = Notification.fromEvent(TestEvents.created("evt-8"), NotificationType.BOOKED, LocalDateTime.now(CLOCK));
        sent.recordDelivery(true, null, 3, LocalDateTime.now(CLOCK));
        when(repository.findById(5L)).thenReturn(Optional.of(sent));

        assertThatThrownBy(() -> service.retry(5L)).isInstanceOf(ConflictException.class);
        verifyNoInteractions(sender);
    }

    @Test
    void retryJobDeliversEveryFailedNotificationWithAttemptsLeft() {
        Notification a = failedNotification();
        Notification b = failedNotification();
        when(repository.findTop50ByStatusAndAttemptCountLessThanOrderByIdAsc(NotificationStatus.FAILED, 3))
                .thenReturn(List.of(a, b));

        int retried = service.retryFailed();

        assertThat(retried).isEqualTo(2);
        assertThat(a.getStatus()).isEqualTo(NotificationStatus.SENT);
        assertThat(b.getStatus()).isEqualTo(NotificationStatus.SENT);
    }
}
