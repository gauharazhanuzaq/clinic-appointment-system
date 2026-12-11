package kz.clinic.schedule.event;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDateTime;
import java.util.List;

public interface OutboxRepository extends JpaRepository<OutboxEvent, Long> {

    List<OutboxEvent> findByStatusAndNextAttemptAtLessThanEqualOrderByIdAsc(OutboxStatus status, LocalDateTime now, Pageable page);

    List<OutboxEvent> findByAggregateIdOrderByIdAsc(Long aggregateId);

    long countByStatus(OutboxStatus status);
}
