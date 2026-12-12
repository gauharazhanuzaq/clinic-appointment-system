
package kz.clinic.notification.consumer;

import kz.clinic.common.event.EventTypes;
import kz.clinic.notification.TestEvents;
import kz.clinic.notification.config.KafkaConsumerConfig;
import kz.clinic.notification.domain.Notification;
import kz.clinic.notification.domain.NotificationAttempt;
import kz.clinic.notification.domain.NotificationStatus;
import kz.clinic.notification.domain.NotificationType;
import kz.clinic.notification.repository.NotificationAttemptRepository;
import kz.clinic.notification.repository.NotificationRepository;
import kz.clinic.notification.repository.NotificationSpecifications;
import org.apache.kafka.clients.admin.NewTopic;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.consumer.KafkaConsumer;
import org.apache.kafka.common.TopicPartition;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.kafka.config.TopicBuilder;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.kafka.KafkaContainer;
import org.testcontainers.postgresql.PostgreSQLContainer;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

@Testcontainers
@ActiveProfiles("test")
@SpringBootTest(properties = {
        "spring.kafka.admin.auto-create=true",
        "spring.kafka.producer.key-serializer=org.apache.kafka.common.serialization.StringSerializer",
        "spring.kafka.producer.value-serializer=org.apache.kafka.common.serialization.StringSerializer"
})
@Import(AppointmentEventConsumerKafkaTest.KafkaTestConfig.class)
class AppointmentEventConsumerKafkaTest {

    @Container
    static final PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:17-alpine")
            .withDatabaseName("notification_test_db")
            .withUsername("test")
            .withPassword("test");

    @Container
    static final KafkaContainer kafka = new KafkaContainer("apache/kafka-native:4.3.2");

    @DynamicPropertySource
    static void configureProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", postgres::getJdbcUrl);
        registry.add("spring.datasource.username", postgres::getUsername);
        registry.add("spring.datasource.password", postgres::getPassword);
        registry.add("spring.kafka.bootstrap-servers", kafka::getBootstrapServers);
    }

    @Autowired
    KafkaTemplate<String, String> kafkaTemplate;

    @Autowired
    NotificationRepository notifications;

    @Autowired
    NotificationAttemptRepository attempts;

    private static String unique(String prefix) {
        return prefix + "-" + UUID.randomUUID();
    }

    private void send(long appointmentId, String json) {
        // Events of one appointment stay in order.
        kafkaTemplate.send(EventTypes.APPOINTMENT_EVENTS_TOPIC, String.valueOf(appointmentId), json);
    }

    private Notification awaitNotification(String eventId) {
        await().atMost(Duration.ofSeconds(30)).untilAsserted(() ->
                assertThat(notifications.findByEventId(eventId)).isPresent());
        return notifications.findByEventId(eventId).orElseThrow();
    }

    @Test
    void createdEventBecomesASentNotificationWithOneDeliveryAttempt() {
        String eventId = unique("evt-created");

        send(101, TestEvents.json(eventId, EventTypes.APPOINTMENT_CREATED, 101, 201, 301, null));

        Notification n = awaitNotification(eventId);
        assertThat(n.getType()).isEqualTo(NotificationType.BOOKED);
        assertThat(n.getStatus()).isEqualTo(NotificationStatus.SENT);
        assertThat(n.getPatientId()).isEqualTo(201L);

        List<NotificationAttempt> history =
                attempts.findByNotification_IdOrderByAttemptNoAsc(n.getId());

        assertThat(history).singleElement().satisfies(a -> assertThat(a.isSuccess()).isTrue());
    }

    @Test
    void allFiveEventTypesOfTheContractAreProcessed() {
        long appointmentId = 60_000L
                + Math.abs(UUID.randomUUID().getMostSignificantBits() % 10_000L);

        Map<String, NotificationType> expected = Map.of(
                unique("evt-c"), NotificationType.BOOKED,
                unique("evt-f"), NotificationType.CONFIRMED,
                unique("evt-x"), NotificationType.CANCELLED,
                unique("evt-r"), NotificationType.RESCHEDULED,
                unique("evt-m"), NotificationType.REMINDER
        );

        expected.forEach((eventId, type) -> {
            String extra = switch (type) {
                case CANCELLED -> "\"cancellationReason\":\"Doctor is ill\"";
                case RESCHEDULED -> "\"previousAppointmentDate\":\"2026-12-14T09:00:00\"";
                default -> null;
            };

            send(appointmentId,
                    TestEvents.json(eventId, type.eventType(), appointmentId, 202, 302, extra));
        });

        expected.forEach((eventId, type) ->
                assertThat(awaitNotification(eventId).getType()).isEqualTo(type));

        Notification cancelled = notifications.findAll(
                Specification.allOf(
                        NotificationSpecifications.forAppointment(appointmentId),
                        NotificationSpecifications.ofType(NotificationType.CANCELLED)
                )
        ).getFirst();

        assertThat(cancelled.getMessage()).contains("Doctor is ill");
    }

    @Test
    void aDuplicateEventDoesNotCreateASecondNotification() {
        long appointmentId = 70_000L
                + Math.abs(UUID.randomUUID().getMostSignificantBits() % 10_000L);

        String eventId = unique("evt-dup");
        String sentinelId = unique("evt-sentinel");

        String json = TestEvents.json(
                eventId, EventTypes.APPOINTMENT_CREATED, appointmentId, 203, 303, null);

        send(appointmentId, json);
        send(appointmentId, json);
        send(appointmentId,
                TestEvents.json(sentinelId, EventTypes.APPOINTMENT_CONFIRMED,
                        appointmentId, 203, 303, null));

        awaitNotification(sentinelId);

        long forAppointment =
                notifications.count(NotificationSpecifications.forAppointment(appointmentId));

        assertThat(forAppointment).isEqualTo(2);
    }

    @Test
    void aMalformedMessageGoesToTheDeadLetterTopicAndTheConsumerKeepsWorking() {
        String garbage = "this is definitely not json " + UUID.randomUUID();
        String eventId = unique("evt-after-garbage");

        send(404, garbage);
        send(404, TestEvents.json(
                eventId, EventTypes.APPOINTMENT_CREATED, 404, 204, 304, null));

        assertThat(awaitNotification(eventId).getStatus()).isEqualTo(NotificationStatus.SENT);

        await().atMost(Duration.ofSeconds(30)).untilAsserted(() ->
                assertThat(readDeadLetters())
                        .anySatisfy(record -> assertThat(record.value()).isEqualTo(garbage)));
    }

    @Test
    void anEventOfAnUnknownTypeGoesToTheDeadLetterTopicToo() {
        String eventId = unique("evt-unknown");
        String json = TestEvents.json(eventId, "SomethingElse", 405, 205, 305, null);

        send(405, json);

        await().atMost(Duration.ofSeconds(30)).untilAsserted(() ->
                assertThat(readDeadLetters())
                        .anySatisfy(record -> assertThat(record.value()).contains(eventId)));

        assertThat(notifications.findByEventId(eventId)).isEmpty();
    }

    /** Reads everything that is in appointment-events.DLT right now. */
    private List<ConsumerRecord<String, String>> readDeadLetters() {
        Map<String, Object> config = Map.of(
                ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG, kafka.getBootstrapServers(),
                ConsumerConfig.GROUP_ID_CONFIG, "dlt-test-" + UUID.randomUUID(),
                ConsumerConfig.AUTO_OFFSET_RESET_CONFIG, "earliest",
                ConsumerConfig.KEY_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class,
                ConsumerConfig.VALUE_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class
        );

        List<ConsumerRecord<String, String>> result = new ArrayList<>();

        try (KafkaConsumer<String, String> consumer = new KafkaConsumer<>(config)) {
            // Assign partitions directly to avoid repeated consumer group rebalances.
            List<TopicPartition> partitions =
                    consumer.partitionsFor(KafkaConsumerConfig.APPOINTMENT_EVENTS_DLT)
                            .stream()
                            .map(info -> new TopicPartition(info.topic(), info.partition()))
                            .toList();

            consumer.assign(partitions);
            consumer.seekToBeginning(partitions);

            long deadline = System.currentTimeMillis() + 3_000;

            while (System.currentTimeMillis() < deadline) {
                var polled = consumer.poll(Duration.ofMillis(250));
                polled.forEach(result::add);

                if (!result.isEmpty() && polled.isEmpty()) {
                    break;
                }
            }
        }

        return result;
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class KafkaTestConfig {

        /** The test declares the appointment topic because it runs independently. */
        @Bean
        NewTopic appointmentEventsTopic() {
            return TopicBuilder.name(EventTypes.APPOINTMENT_EVENTS_TOPIC)
                    .partitions(3)
                    .replicas(1)
                    .build();
        }
    }
}
