
package kz.clinic.notification.consumer;

import java.time.Duration;
import java.util.Optional;

import kz.clinic.notification.entity.Notification;
import kz.clinic.notification.repository.NotificationRepository;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.config.TopicBuilder;
import org.apache.kafka.clients.admin.NewTopic;

import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.kafka.KafkaContainer;
import org.testcontainers.postgresql.PostgreSQLContainer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

@Testcontainers
@org.springframework.test.context.ActiveProfiles("test")
@SpringBootTest(properties = {
        "spring.kafka.producer.key-serializer=org.apache.kafka.common.serialization.StringSerializer",
        "spring.kafka.producer.value-serializer=org.apache.kafka.common.serialization.StringSerializer"
})
@Import(AppointmentEventConsumerKafkaTest.KafkaTestConfig.class)
class AppointmentEventConsumerKafkaTest {

    @Container
    static final PostgreSQLContainer postgres =
            new PostgreSQLContainer("postgres:17-alpine")
                    .withDatabaseName("notification_test_db")
                    .withUsername("test")
                    .withPassword("test");

    @Container
    static final KafkaContainer kafka =
            new KafkaContainer("apache/kafka-native:4.3.2");

    @DynamicPropertySource
    static void configureProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", postgres::getJdbcUrl);
        registry.add("spring.datasource.username", postgres::getUsername);
        registry.add("spring.datasource.password", postgres::getPassword);

        registry.add("spring.kafka.bootstrap-servers",
                kafka::getBootstrapServers);
    }

    @Autowired
    private KafkaTemplate<String, String> kafkaTemplate;

    @Autowired
    private NotificationRepository notificationRepository;

    @Test
    void shouldConsumeAppointmentCreatedEventAndSaveNotification() {

        String event = """
                {
                  "eventId": "evt-kafka-integration-001",
                  "eventType": "AppointmentCreated",
                  "occurredAt": "2026-12-02T17:00:00",
                  "appointmentId": 101,
                  "patientId": 201,
                  "doctorId": 301,
                  "appointmentDate": "2026-12-15T10:00:00"
                }
                """;

        kafkaTemplate.send("appointment-events", event);

        await()
                .atMost(Duration.ofSeconds(20))
                .untilAsserted(() -> {
                    Optional<Notification> result =
                            notificationRepository.findByEventId(
                                    "evt-kafka-integration-001"
                            );

                    assertThat(result).isPresent();
                    assertThat(result.get().getAppointmentId())
                            .isEqualTo(101L);
                    assertThat(result.get().getPatientId())
                            .isEqualTo(201L);
                });
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class KafkaTestConfig {

        @Bean
        NewTopic appointmentEventsTopic() {
            return TopicBuilder.name("appointment-events")
                    .partitions(3)
                    .replicas(1)
                    .build();
        }
    }
}
