package kz.clinic.notification.consumer;

import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import kz.clinic.common.event.AppointmentEvent;
import kz.clinic.notification.TestEvents;
import kz.clinic.notification.metrics.NotificationMetrics;
import kz.clinic.notification.service.InvalidEventException;
import kz.clinic.notification.service.NotificationService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import tools.jackson.databind.json.JsonMapper;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

/** The consumer only parses and delegates; errors must reach the Kafka error handler (retry / dead letter). */
class AppointmentEventConsumerTest {

    private NotificationService service;
    private SimpleMeterRegistry registry;
    private AppointmentEventConsumer consumer;

    @BeforeEach
    void setUp() {
        service = mock(NotificationService.class);
        registry = new SimpleMeterRegistry();
        consumer = new AppointmentEventConsumer(JsonMapper.builder().build(), service, new NotificationMetrics(registry));
    }

    @Test
    void validMessageIsParsedAndHandled() {
        consumer.consume(TestEvents.json("evt-001", "AppointmentCreated", 101, 201, 301, null));

        ArgumentCaptor<AppointmentEvent> captor = ArgumentCaptor.forClass(AppointmentEvent.class);
        verify(service).handle(captor.capture());
        assertThat(captor.getValue().eventId()).isEqualTo("evt-001");
        assertThat(captor.getValue().patientId()).isEqualTo(201L);
        assertThat(captor.getValue().appointmentDate()).isEqualTo(TestEvents.APPOINTMENT_DATE);
        assertThat(registry.counter("notification.events.received").count()).isEqualTo(1.0);
    }

    @Test
    void optionalFieldsOfTheContractAreRead() {
        consumer.consume(TestEvents.json("evt-002", "AppointmentCancelled", 101, 201, 301,
                "\"cancellationReason\":\"Doctor is ill\""));

        ArgumentCaptor<AppointmentEvent> captor = ArgumentCaptor.forClass(AppointmentEvent.class);
        verify(service).handle(captor.capture());
        assertThat(captor.getValue().cancellationReason()).isEqualTo("Doctor is ill");
    }

    @Test
    void malformedJsonIsRejectedAsInvalidSoItGoesToTheDeadLetterTopic() {
        assertThatThrownBy(() -> consumer.consume("this is not json"))
                .isInstanceOf(InvalidEventException.class);

        verifyNoInteractions(service);
        assertThat(registry.counter("notification.events.invalid").count()).isEqualTo(1.0);
    }

    @Test
    void emptyMessageIsInvalidToo() {
        assertThatThrownBy(() -> consumer.consume("  ")).isInstanceOf(InvalidEventException.class);
        assertThatThrownBy(() -> consumer.consume(null)).isInstanceOf(InvalidEventException.class);
        verifyNoInteractions(service);
    }

    @Test
    void invalidEventFromTheServiceIsCountedAndRethrown() {
        doThrow(new InvalidEventException("Unsupported event type: X")).when(service).handle(any());

        assertThatThrownBy(() -> consumer.consume(TestEvents.json("evt-3", "X", 1, 2, 3, null)))
                .isInstanceOf(InvalidEventException.class);

        assertThat(registry.counter("notification.events.invalid").count()).isEqualTo(1.0);
        assertThat(registry.counter("notification.events.failed").count()).isZero();
    }

    @Test
    void technicalFailureIsCountedAndRethrownSoTheRecordIsRetried() {
        doThrow(new IllegalStateException("database is down")).when(service).handle(any());

        assertThatThrownBy(() -> consumer.consume(TestEvents.json("evt-4", "AppointmentCreated", 1, 2, 3, null)))
                .isInstanceOf(IllegalStateException.class);

        assertThat(registry.counter("notification.events.failed").count()).isEqualTo(1.0);
        assertThat(registry.counter("notification.events.invalid").count()).isZero();
    }
}
