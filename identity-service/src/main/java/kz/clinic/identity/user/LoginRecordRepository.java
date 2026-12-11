package kz.clinic.identity.user;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
public interface LoginRecordRepository extends JpaRepository<LoginRecord,Long> {
    Page<LoginRecord> findByUserId(Long userId, Pageable pageable);
}
