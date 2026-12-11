package kz.clinic.appointment.domain;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;

public interface AppointmentRepository extends JpaRepository<Appointment, Long> {

    boolean existsByPatientIdAndAppointmentDateAndActiveSlotIdIsNotNull(Long patientId, LocalDateTime date);

    boolean existsByPatientIdAndAppointmentDateAndActiveSlotIdIsNotNullAndIdNot(Long patientId, LocalDateTime date, Long id);

    List<Appointment> findByStatusAndCreatedAtBefore(AppointmentStatus status, LocalDateTime before);

    List<Appointment> findTop50BySlotReleasePendingTrueAndUpdatedAtBeforeOrderByIdAsc(LocalDateTime before);

    List<Appointment> findTop100ByStatusAndReminderRequestedFalseAndAppointmentDateBetweenOrderByAppointmentDateAsc(
            AppointmentStatus status, LocalDateTime from, LocalDateTime to);

    @Transactional
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query(nativeQuery = true, value = "update appointments set lease_until = :until where id = :id and (lease_until is null or lease_until < :now)")
    int acquireLease(@Param("id") Long id, @Param("now") LocalDateTime now, @Param("until") LocalDateTime until);

    @Transactional
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query(nativeQuery = true, value = "update appointments set lease_until = null where id = :id")
    int releaseLease(@Param("id") Long id);

    @Transactional
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("update Appointment a set a.slotReleasePending = false where a.id = :id")
    int markSlotReleased(@Param("id") Long id);
}
