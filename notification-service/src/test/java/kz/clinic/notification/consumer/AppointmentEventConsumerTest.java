
package kz.clinic.notification.consumer;

import tools.jackson.databind.json.JsonMapper;
import kz.clinic.notification.entity.Notification;
import kz.clinic.notification.metrics.NotificationMetrics;
import kz.clinic.notification.repository.NotificationRepository;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;
import static org.junit.jupiter.api.Assertions.assertThrows;

class AppointmentEventConsumerTest {

    private NotificationRepository notificationRepository;
    private AppointmentEventConsumer consumer;
    private SimpleMeterRegistry registry;

    @BeforeEach
    void setUp() {
        notificationRepository = mock(NotificationRepository.class);
        registry = new SimpleMeterRegistry();

        NotificationMetrics metrics = new NotificationMetrics(registry);

        consumer = new AppointmentEventConsumer(
                JsonMapper.builder().build(),
                notificationRepository,
                metrics
        );
    }

    @Test
    void shouldSaveNotificationWhenAppointmentCreated() {
        String message = """
                {
                  "eventId": "evt-001",
                  "eventType": "AppointmentCreated",
                  "occurredAt": "2026-12-10T09:00:00",
                  "appointmentId": 101,
                  "patientId": 201,
                  "doctorId": 301,
                  "appointmentDate": "2026-12-15T10:00:00"
                }
                """;

        when(notificationRepository.existsByEventId("evt-001"))
                .thenReturn(false);

        consumer.consume(message);

        verify(notificationRepository).save(any(Notification.class));

        assertEquals(1.0, registry.counter("notification.events.received").count());
        assertEquals(1.0, registry.counter("notification.events.processed").count());
    }

    @Test
    void shouldIgnoreDuplicateEvent() {
        String message = """
                {
                  "eventId": "evt-001",
                  "eventType": "AppointmentCreated",
                  "occurredAt": "2026-12-10T09:00:00",
                  "appointmentId": 101,
                  "patientId": 201,
                  "doctorId": 301,
                  "appointmentDate": "2026-12-15T10:00:00"
                }
                """;

        when(notificationRepository.existsByEventId("evt-001"))
                .thenReturn(true);

        consumer.consume(message);

        verify(notificationRepository, never()).save(any(Notification.class));

        assertEquals(1.0, registry.counter("notification.events.received").count());
        assertEquals(1.0, registry.counter("notification.events.duplicates").count());
        assertEquals(0.0, registry.counter("notification.events.processed").count());
    }

    @Test
    void shouldNotSaveInvalidJson() {
        consumer.consume("{ invalid json }");

        verify(notificationRepository, never()).save(any(Notification.class));

        assertEquals(1.0, registry.counter("notification.events.received").count());
        assertEquals(1.0, registry.counter("notification.events.invalid").count());
    }

@Test
void shouldIgnoreUnsupportedEventType() {
    String message = """
            {
              "eventId": "evt-002",
              "eventType": "AppointmentCancelled",
              "occurredAt": "2026-12-10T09:00:00",
              "appointmentId": 101,
              "patientId": 201,
              "doctorId": 301,
              "appointmentDate": "2026-12-15T10:00:00"
            }
            """;

    consumer.consume(message);

    verify(notificationRepository, never()).save(any(Notification.class));

    assertEquals(1.0, registry.counter("notification.events.unsupported").count());
}

@Test
void shouldIncrementFailedMetricWhenDatabaseFails() {
    String message = """
            {
              "eventId": "evt-003",
              "eventType": "AppointmentCreated",
              "occurredAt": "2026-12-10T09:00:00",
              "appointmentId": 101,
              "patientId": 201,
              "doctorId": 301,
              "appointmentDate": "2026-12-15T10:00:00"
            }
            """;

    when(notificationRepository.existsByEventId("evt-003"))
            .thenReturn(false);

    when(notificationRepository.save(any(Notification.class)))
            .thenThrow(new RuntimeException("Database unavailable"));

    assertThrows(RuntimeException.class, () -> consumer.consume(message));

    assertEquals(1.0, registry.counter("notification.events.failed").count());
    assertEquals(0.0, registry.counter("notification.events.processed").count());
}

}
