
package kz.clinic.notification.repository;

import kz.clinic.common.event.EventTypes;
import kz.clinic.notification.TestEvents;
import kz.clinic.notification.domain.Notification;
import kz.clinic.notification.domain.NotificationAttempt;
import kz.clinic.notification.domain.NotificationStatus;
import kz.clinic.notification.domain.NotificationType;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.annotation.Transactional;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

import static kz.clinic.notification.repository.NotificationSpecifications.forPatient;
import static kz.clinic.notification.repository.NotificationSpecifications.ofType;
import static kz.clinic.notification.repository.NotificationSpecifications.withStatus;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@Testcontainers
@ActiveProfiles("test")
@SpringBootTest(properties = "spring.kafka.listener.auto-startup=false")
class NotificationRepositoryIntegrationTest {

    @Container
    static final PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:17-alpine")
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
    NotificationRepository notifications;

    @Autowired
    NotificationAttemptRepository attempts;

    private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 10, 12, 0);

    private Notification create(long patientId, NotificationType type) {
        Notification n = Notification.fromEvent(
                TestEvents.event(
                        "evt-" + UUID.randomUUID(),
                        type.eventType(),
                        500L,
                        patientId,
                        301L,
                        null,
                        type == NotificationType.RESCHEDULED ? NOW : null
                ),
                type,
                NOW
        );
        return notifications.saveAndFlush(n);
    }

    @Test
    void notificationWithItsAttemptsIsStoredInOrder() {
        Notification n = Notification.fromEvent(
                TestEvents.created("evt-" + UUID.randomUUID()),
                NotificationType.BOOKED,
                NOW
        );
        n.recordDelivery(false, "smtp down", 3, NOW);
        n.recordDelivery(true, null, 3, NOW.plusMinutes(1));

        Notification saved = notifications.saveAndFlush(n);

        List<NotificationAttempt> stored =
                attempts.findByNotification_IdOrderByAttemptNoAsc(saved.getId());

        assertThat(stored).extracting(NotificationAttempt::getAttemptNo).containsExactly(1, 2);
        assertThat(stored).extracting(NotificationAttempt::isSuccess).containsExactly(false, true);
        assertThat(stored.getFirst().getError()).isEqualTo("smtp down");
        assertThat(notifications.findById(saved.getId()).orElseThrow().getStatus())
                .isEqualTo(NotificationStatus.SENT);
    }

    @Test
    void theSameEventIdCannotBeStoredTwice() {
        String eventId = "evt-" + UUID.randomUUID();

        notifications.saveAndFlush(
                Notification.fromEvent(TestEvents.created(eventId), NotificationType.BOOKED, NOW)
        );

        assertThat(notifications.existsByEventId(eventId)).isTrue();

        assertThatThrownBy(() -> notifications.saveAndFlush(
                Notification.fromEvent(TestEvents.created(eventId), NotificationType.BOOKED, NOW)
        )).isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void filtersAndPagingWork() {
        long patient = 880_000L
                + Math.abs(UUID.randomUUID().getMostSignificantBits() % 100_000L);

        create(patient, NotificationType.BOOKED);
        create(patient, NotificationType.BOOKED);

        Notification confirmed = create(patient, NotificationType.CONFIRMED);
        confirmed.recordDelivery(true, null, 3, NOW);
        notifications.saveAndFlush(confirmed);

        create(patient + 1, NotificationType.BOOKED);

        Page<Notification> all = notifications.findAll(
                Specification.allOf(forPatient(patient)),
                PageRequest.of(0, 2)
        );

        Page<Notification> booked = notifications.findAll(
                Specification.allOf(forPatient(patient), ofType(NotificationType.BOOKED)),
                PageRequest.of(0, 10)
        );

        Page<Notification> sent = notifications.findAll(
                Specification.allOf(forPatient(patient), withStatus(NotificationStatus.SENT)),
                PageRequest.of(0, 10)
        );

        assertThat(all.getTotalElements()).isEqualTo(3);
        assertThat(all.getContent()).hasSize(2);
        assertThat(booked.getTotalElements()).isEqualTo(2);
        assertThat(sent.getContent()).singleElement()
                .extracting(Notification::getType)
                .isEqualTo(NotificationType.CONFIRMED);
    }

    @Test
    @Transactional
    void optimisticLockingVersionGrowsWithEachUpdate() {
        Notification n = create(777_001L, NotificationType.BOOKED);
        long before = notifications.findById(n.getId()).orElseThrow().getVersion();

        Notification loaded = notifications.findById(n.getId()).orElseThrow();
        loaded.recordDelivery(true, null, 3, NOW);
        notifications.saveAndFlush(loaded);

        assertThat(notifications.findById(n.getId()).orElseThrow().getVersion())
                .isGreaterThan(before);
    }

    @Test
    void demoDataFromTheSeedMigrationIsPresent() {
        Notification failed = notifications.findByEventId("seed-evt-003").orElseThrow();

        assertThat(failed.getStatus()).isEqualTo(NotificationStatus.FAILED);
        assertThat(failed.getAttemptCount()).isEqualTo(3);
        assertThat(failed.canBeRetried(3)).isFalse();
        assertThat(attempts.findByNotification_IdOrderByAttemptNoAsc(failed.getId())).hasSize(3);
        assertThat(notifications.findByEventId("seed-evt-001").orElseThrow().getType())
                .isEqualTo(NotificationType.BOOKED);
    }

    @Test
    void statusCountsAreGrouped() {
        List<NotificationRepository.StatusCount> counts = notifications.countGroupedByStatus();

        assertThat(counts).extracting(NotificationRepository.StatusCount::getStatus)
                .contains(NotificationStatus.SENT, NotificationStatus.FAILED);
        assertThat(counts).allSatisfy(c -> assertThat(c.getTotal()).isPositive());
    }

    @Test
    void failedNotificationsWithAttemptsLeftAreFoundForTheRetryJob() {
        Notification n = create(777_002L, NotificationType.REMINDER);
        n.recordDelivery(false, "boom", 3, NOW);
        notifications.saveAndFlush(n);

        List<Notification> due =
                notifications.findTop50ByStatusAndAttemptCountLessThanOrderByIdAsc(
                        NotificationStatus.FAILED, 3
                );

        assertThat(due).extracting(Notification::getId).contains(n.getId());
        assertThat(due).extracting(Notification::getEventId).doesNotContain("seed-evt-003");
        assertThat(EventTypes.REMINDER_REQUESTED).isEqualTo(n.getEventType());
    }
}
