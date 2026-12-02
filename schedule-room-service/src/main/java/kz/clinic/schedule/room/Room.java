package kz.clinic.schedule.room;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.LocalDateTime;

@Entity
@Table(name = "rooms")
public class Room {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true, length = 32)
    private String code;

    @Column(nullable = false, length = 128)
    private String name;

    private Integer floor;

    @Column(nullable = false)
    private boolean active = true;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

    protected Room() {
    }

    public Room(String code, String name, Integer floor, LocalDateTime now) {
        this.code = code;
        this.name = name;
        this.floor = floor;
        this.createdAt = now;
        this.updatedAt = now;
    }

    public void update(String code, String name, Integer floor, LocalDateTime now) {
        this.code = code;
        this.name = name;
        this.floor = floor;
        this.updatedAt = now;
    }

    public void deactivate(LocalDateTime now) {
        this.active = false;
        this.updatedAt = now;
    }

    public Long getId() { return id; }
    public String getCode() { return code; }
    public String getName() { return name; }
    public Integer getFloor() { return floor; }
    public boolean isActive() { return active; }
    public LocalDateTime getCreatedAt() { return createdAt; }
    public LocalDateTime getUpdatedAt() { return updatedAt; }
}
