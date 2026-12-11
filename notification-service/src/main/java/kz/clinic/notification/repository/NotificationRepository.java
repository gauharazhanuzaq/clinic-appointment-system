package kz.clinic.notification.repository;

import kz.clinic.notification.domain.Notification;
import kz.clinic.notification.domain.NotificationStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;

import java.util.List;
import java.util.Optional;

public interface NotificationRepository extends JpaRepository<Notification, Long>, JpaSpecificationExecutor<Notification> {

    Optional<Notification> findByEventId(String eventId);

    boolean existsByEventId(String eventId);

    long countByStatus(NotificationStatus status);

    /** FAILED notifications that still have delivery attempts left (used by the retry job). */
    List<Notification> findTop50ByStatusAndAttemptCountLessThanOrderByIdAsc(NotificationStatus status, int attemptCount);

    @Query("select n.status as status, count(n) as total from Notification n group by n.status")
    List<StatusCount> countGroupedByStatus();

    /** Row of {@link #countGroupedByStatus()}. */
    interface StatusCount {
        NotificationStatus getStatus();

        long getTotal();
    }
}
