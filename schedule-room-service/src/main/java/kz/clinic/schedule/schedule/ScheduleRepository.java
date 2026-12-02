package kz.clinic.schedule.schedule;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;

public interface ScheduleRepository extends JpaRepository<Schedule, Long> {

    @Query("""
            select count(s) > 0 from Schedule s
            where s.doctorId = :doctorId and s.workDate = :date
              and s.startTime < :endTime and s.endTime > :startTime
            """)
    boolean doctorHasOverlap(@Param("doctorId") Long doctorId, @Param("date") LocalDate date,
                             @Param("startTime") LocalTime startTime, @Param("endTime") LocalTime endTime);

    @Query("""
            select count(s) > 0 from Schedule s
            where s.room.id = :roomId and s.workDate = :date
              and s.startTime < :endTime and s.endTime > :startTime
            """)
    boolean roomHasOverlap(@Param("roomId") Long roomId, @Param("date") LocalDate date,
                           @Param("startTime") LocalTime startTime, @Param("endTime") LocalTime endTime);

    boolean existsByRoomIdAndWorkDateGreaterThanEqual(Long roomId, LocalDate date);

    @Query("""
            select s from Schedule s join fetch s.room
            where (:doctorId is null or s.doctorId = :doctorId)
              and (:roomId is null or s.room.id = :roomId)
              and s.workDate between :from and :to
            order by s.workDate, s.startTime
            """)
    List<Schedule> search(@Param("doctorId") Long doctorId, @Param("roomId") Long roomId,
                          @Param("from") LocalDate from, @Param("to") LocalDate to);
}
