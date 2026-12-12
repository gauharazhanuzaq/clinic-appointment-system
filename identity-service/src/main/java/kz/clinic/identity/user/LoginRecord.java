package kz.clinic.identity.user;
import jakarta.persistence.*;
import java.time.LocalDateTime;
@Entity
@Table(name="login_records")
public class LoginRecord {
    @Id @GeneratedValue(strategy=GenerationType.IDENTITY) private Long id;
    @ManyToOne(fetch=FetchType.LAZY, optional=false) @JoinColumn(name="user_id", nullable=false) private UserAccount user;
    @Column(name="logged_in_at", nullable=false) private LocalDateTime loggedInAt;
    protected LoginRecord() {}
    LoginRecord(UserAccount user) { this.user=user; this.loggedInAt=LocalDateTime.now(); }
    public Long getId() { return id; }
    public LocalDateTime getLoggedInAt() { return loggedInAt; }
}
