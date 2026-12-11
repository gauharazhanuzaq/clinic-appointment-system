
package kz.clinic.notification.repository;

import kz.clinic.notification.entity.Notification;
import kz.clinic.notification.entity.NotificationStatus;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import java.time.LocalDateTime;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;

@Testcontainers
@org.springframework.test.context.ActiveProfiles("test")
@SpringBootTest(properties = {
        "spring.kafka.listener.auto-startup=false"
})
class NotificationRepositoryIntegrationTest {

    @Container
    static final PostgreSQLContainer postgres =
            new PostgreSQLContainer("postgres:17-alpine")
                    .withDatabaseName("notification_test_db")
                    .withUsername("test")
                    .withPassword("test");

    @DynamicPropertySource
    static void configureProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", postgres::getJdbcUrl);
        registry.add("spring.datasource.username", postgres::getUsername);
        registry.add("spring.datasource.password", postgres::getPassword);
    }

    @Autowired
    private NotificationRepository notificationRepository;

    @Test
    void shouldSaveNotificationToPostgres() {
        Notification notification = new Notification(
                "evt-integration-001",
                101L,
                201L,
                301L,
                "AppointmentCreated",
                LocalDateTime.of(2026, 12, 15, 10, 0)
        );

        Notification saved = notificationRepository.saveAndFlush(notification);

        assertThat(saved.getId()).isNotNull();

        Optional<Notification> result =
                notificationRepository.findByEventId("evt-integration-001");

        assertThat(result).isPresent();
        assertThat(result.get().getAppointmentId()).isEqualTo(101L);
        assertThat(result.get().getPatientId()).isEqualTo(201L);
        assertThat(result.get().getStatus())
                .isEqualTo(NotificationStatus.PENDING);
    }
}
