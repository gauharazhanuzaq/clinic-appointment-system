package kz.clinic.notification.repository;

import kz.clinic.notification.domain.Notification;
import kz.clinic.notification.domain.NotificationStatus;
import kz.clinic.notification.domain.NotificationType;
import org.springframework.data.jpa.domain.Specification;

import java.time.LocalDateTime;

/** Building blocks of the filtered search. A null argument means "no filter". */
public final class NotificationSpecifications {

    private NotificationSpecifications() {
    }

    public static Specification<Notification> forPatient(Long patientId) {
        return patientId == null ? null : (root, query, cb) -> cb.equal(root.get("patientId"), patientId);
    }

    public static Specification<Notification> forDoctor(Long doctorId) {
        return doctorId == null ? null : (root, query, cb) -> cb.equal(root.get("doctorId"), doctorId);
    }

    public static Specification<Notification> forAppointment(Long appointmentId) {
        return appointmentId == null ? null : (root, query, cb) -> cb.equal(root.get("appointmentId"), appointmentId);
    }

    public static Specification<Notification> withStatus(NotificationStatus status) {
        return status == null ? null : (root, query, cb) -> cb.equal(root.get("status"), status);
    }

    public static Specification<Notification> ofType(NotificationType type) {
        return type == null ? null : (root, query, cb) -> cb.equal(root.get("type"), type);
    }

    public static Specification<Notification> createdFrom(LocalDateTime from) {
        return from == null ? null : (root, query, cb) -> cb.greaterThanOrEqualTo(root.<LocalDateTime>get("createdAt"), from);
    }

    public static Specification<Notification> createdBefore(LocalDateTime to) {
        return to == null ? null : (root, query, cb) -> cb.lessThan(root.<LocalDateTime>get("createdAt"), to);
    }
}
