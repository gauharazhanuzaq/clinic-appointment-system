package kz.clinic.appointment;

import kz.clinic.appointment.client.SlotAvailability;
import kz.clinic.common.security.CurrentUser;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.Set;


@SpringBootApplication
@ConfigurationPropertiesScan
public final class TestData {

    public static final Long PATIENT = 7L;
    public static final Long OTHER_PATIENT = 8L;
    public static final Long DOCTOR = 30L;
    public static final Long OTHER_DOCTOR = 31L;
    public static final Long ADMIN = 1L;

    private TestData() {
    }

    /** The service runs on the clinic clock (Asia/Almaty); tests must use the same zone, wherever the CI machine is. */
    public static LocalDateTime now() {
        return LocalDateTime.now(ZoneId.of("Asia/Almaty"));
    }

    public static CurrentUser patient(Long id) {
        return new CurrentUser(id, Set.of("PATIENT"));
    }

    public static CurrentUser doctor(Long id) {
        return new CurrentUser(id, Set.of("DOCTOR"));
    }

    public static CurrentUser admin() {
        return new CurrentUser(ADMIN, Set.of("ADMIN"));
    }

    /** A start time safely in the future, at a whole hour. */
    public static LocalDateTime inDays(int days) {
        return now().plusDays(days).truncatedTo(ChronoUnit.HOURS);
    }

    public static SlotAvailability free(Long slotId, Long doctorId, LocalDateTime start) {
        return new SlotAvailability(slotId, true, "AVAILABLE", doctorId, 1L, start, start.plusMinutes(30), null);
    }

    public static SlotAvailability taken(Long slotId, Long doctorId, LocalDateTime start) {
        return new SlotAvailability(slotId, false, "RESERVED", doctorId, 1L, start, start.plusMinutes(30), "RESERVED");
    }
}
