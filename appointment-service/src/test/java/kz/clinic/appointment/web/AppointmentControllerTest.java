package kz.clinic.appointment.web;

import kz.clinic.appointment.PostgresKafkaIntegrationTest;
import kz.clinic.appointment.client.IdentityClient;
import kz.clinic.appointment.client.ScheduleClient;
import kz.clinic.appointment.domain.AppointmentRepository;
import kz.clinic.appointment.event.OutboxRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.boot.testcontainers.context.ImportTestcontainers;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.time.LocalDateTime;

import static kz.clinic.appointment.TestData.DOCTOR;
import static kz.clinic.appointment.TestData.free;
import static kz.clinic.appointment.TestData.inDays;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** HTTP level: the X-User-* headers (set by the gateway) drive identity and ownership. */
@SpringBootTest
@ImportTestcontainers(PostgresKafkaIntegrationTest.Containers.class)
@AutoConfigureMockMvc
@ActiveProfiles("test")
class AppointmentControllerTest extends kz.clinic.appointment.PostgresKafkaIntegrationTest {

    @Autowired MockMvc mvc;
    @Autowired AppointmentRepository appointments;
    @Autowired OutboxRepository outbox;

    @MockitoBean IdentityClient identity;
    @MockitoBean ScheduleClient schedule;
    @MockitoBean KafkaTemplate<String, String> kafka;

    @BeforeEach
    void setUp() {
        outbox.deleteAll();
        appointments.deleteAll();
        LocalDateTime start = inDays(3);
        when(schedule.availability(100L)).thenReturn(free(100L, DOCTOR, start));
    }

    private String book(String userId) throws Exception {
        String body = mvc.perform(post("/api/appointments")
                        .header("X-User-Id", userId).header("X-User-Roles", "PATIENT")
                        .contentType(MediaType.APPLICATION_JSON).content("{\"slotId\":100}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("PENDING"))
                .andExpect(jsonPath("$.patientId").value(Integer.parseInt(userId)))
                .andExpect(jsonPath("$.doctorId").value(DOCTOR.intValue()))
                .andReturn().getResponse().getContentAsString();
        return body.replaceAll(".*\"id\":(\\d+).*", "$1");
    }

    @Test
    void patientBooksAndReadsTheirAppointment() throws Exception {
        String id = book("7");

        mvc.perform(get("/api/appointments/" + id).header("X-User-Id", "7").header("X-User-Roles", "PATIENT"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.slotId").value(100));
    }

    @Test
    void anotherPatientGets403WithTheSharedErrorFormat() throws Exception {
        String id = book("7");

        mvc.perform(get("/api/appointments/" + id).header("X-User-Id", "8").header("X-User-Roles", "PATIENT"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error").value("RESOURCE_NOT_OWNED"));
    }

    @Test
    void missingIdentityHeadersAreRejected() throws Exception {
        mvc.perform(get("/api/appointments/1")).andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error").value("IDENTITY_CONTEXT_MISSING"));
    }

    @Test
    void invalidBodyIs400WithFieldDetails() throws Exception {
        mvc.perform(post("/api/appointments")
                        .header("X-User-Id", "7").header("X-User-Roles", "PATIENT")
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("VALIDATION_FAILED"));
    }

    @Test
    void unknownAppointmentIs404() throws Exception {
        mvc.perform(get("/api/appointments/999").header("X-User-Id", "7").header("X-User-Roles", "PATIENT"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error").value("APPOINTMENT_NOT_FOUND"));
    }

    @Test
    void doctorConfirms_patientCancels_viaPatch() throws Exception {
        String id = book("7");

        mvc.perform(patch("/api/appointments/" + id + "/confirm").header("X-User-Id", String.valueOf(DOCTOR)).header("X-User-Roles", "DOCTOR"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("CONFIRMED"));

        mvc.perform(patch("/api/appointments/" + id + "/cancel").header("X-User-Id", "7").header("X-User-Roles", "PATIENT")
                        .contentType(MediaType.APPLICATION_JSON).content("{\"reason\":\"moved abroad\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELLED"))
                .andExpect(jsonPath("$.cancellationReason").value("moved abroad"));
    }

    @Test
    void cancelWorksWithoutABody() throws Exception {
        String id = book("7");

        mvc.perform(patch("/api/appointments/" + id + "/cancel").header("X-User-Id", "7").header("X-User-Roles", "PATIENT"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("CANCELLED"));
    }

    @Test
    void listIsScopedToTheCaller() throws Exception {
        book("7");

        mvc.perform(get("/api/appointments").header("X-User-Id", "7").header("X-User-Roles", "PATIENT"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(1));
        mvc.perform(get("/api/appointments").header("X-User-Id", "8").header("X-User-Roles", "PATIENT"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(0));
        mvc.perform(get("/api/appointments?patientId=7").header("X-User-Id", "8").header("X-User-Roles", "PATIENT"))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/appointments").header("X-User-Id", "1").header("X-User-Roles", "ADMIN"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(1));
    }

    @Test
    void deadLetterEndpointsAreAdminOnly() throws Exception {
        mvc.perform(get("/api/appointments/outbox/dead").header("X-User-Id", "7").header("X-User-Roles", "PATIENT"))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/appointments/outbox/dead").header("X-User-Id", "1").header("X-User-Roles", "ADMIN"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(0));
    }
}
