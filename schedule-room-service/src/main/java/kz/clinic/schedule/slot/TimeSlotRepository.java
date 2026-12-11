package kz.clinic.schedule.slot;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

public interface TimeSlotRepository extends JpaRepository<TimeSlot, Long> {

    /** SELECT ... FOR UPDATE: serializes concurrent reserve/release on the same slot. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select t from TimeSlot t where t.id = :id")
    Optional<TimeSlot> findByIdForUpdate(@Param("id") Long id);

    Optional<TimeSlot> findByAppointmentId(Long appointmentId);

    /** The booked slots of a schedule (each holds an appointment id). */
    List<TimeSlot> findBySchedule_IdAndStatusOrderByStartAt(Long scheduleId, SlotStatus status);

    long countBySchedule_Id(Long scheduleId);

    long countBySchedule_IdAndStatus(Long scheduleId, SlotStatus status);

    @Modifying
    @Query("delete from TimeSlot t where t.schedule.id = :scheduleId")
    void deleteByScheduleId(@Param("scheduleId") Long scheduleId);

    @Query("""
            select t from TimeSlot t
            where (:doctorId is null or t.doctorId = :doctorId)
              and (:roomId is null or t.roomId = :roomId)
              and (:status is null or t.status = :status)
              and t.startAt >= :from and t.startAt < :to
            order by t.startAt, t.roomId
            """)
    List<TimeSlot> search(@Param("doctorId") Long doctorId, @Param("roomId") Long roomId,
                          @Param("status") SlotStatus status,
                          @Param("from") LocalDateTime from, @Param("to") LocalDateTime to);
}
