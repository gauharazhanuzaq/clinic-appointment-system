package kz.clinic.notification.repository;

import kz.clinic.notification.domain.NotificationAttempt;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface NotificationAttemptRepository extends JpaRepository<NotificationAttempt, Long> {

    /** One query, no lazy loading of the notification. */
    List<NotificationAttempt> findByNotification_IdOrderByAttemptNoAsc(Long notificationId);
}
