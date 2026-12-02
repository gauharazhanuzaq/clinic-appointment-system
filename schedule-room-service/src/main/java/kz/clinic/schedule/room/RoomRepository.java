package kz.clinic.schedule.room;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface RoomRepository extends JpaRepository<Room, Long> {

    boolean existsByCodeIgnoreCase(String code);

    boolean existsByCodeIgnoreCaseAndIdNot(String code, Long id);

    List<Room> findAllByOrderByCodeAsc();

    List<Room> findByActiveTrueOrderByCodeAsc();
}
