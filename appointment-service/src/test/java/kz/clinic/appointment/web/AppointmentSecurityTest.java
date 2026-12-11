package kz.clinic.appointment.web;

import kz.clinic.appointment.domain.Appointment;
import kz.clinic.appointment.event.OutboxService;
import kz.clinic.appointment.service.AppointmentQueryService;
import kz.clinic.appointment.service.AppointmentService;
import kz.clinic.common.error.ForbiddenException;
import kz.clinic.common.security.DownstreamSecurityFilter;
import kz.clinic.common.security.JwtTokens;
import kz.clinic.common.web.GlobalExceptionHandler;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;

import java.time.LocalDateTime;
import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Security of the Appointment API, without a database or Kafka: the real shared JWT filter (401, role rules -> 403)
 * and the shared error format run in front of the controllers; the services are mocks.
 *
 * <p>Every case is checked on the versioned path /api/v1/appointments; the old path /api/appointments must behave
 * the same, so the key cases are repeated there.
 */
@WebMvcTest({AppointmentController.class, OutboxAdminController.class})
@Import(GlobalExceptionHandler.class)
@ActiveProfiles("test")
class AppointmentSecurityTest {

    private static final String SECRET = "test-only-jwt-secret-12345678901234567890";
    private static final String INTERNAL = "test-only-internal-token-12345678901234567890";
    private static final String BOOK_BODY = "{\"slotId\":100}";

    @TestConfiguration
    static class SecurityConfig {
        @Bean
        DownstreamSecurityFilter downstreamSecurityFilter() {
            return new DownstreamSecurityFilter(SECRET, INTERNAL);
        }
    }

    @Autowired MockMvc mvc;
    @MockitoBean AppointmentService service;
    @MockitoBean AppointmentQueryService queries;
    @MockitoBean OutboxService outbox;

    private final JwtTokens tokens = new JwtTokens(SECRET);

    private String bearer(long id, String role) {
        return "Bearer " + tokens.issue(id, "user" + id + "@example.test", role, 3600);
    }

    private static Appointment appointment(long id, long patientId) {
        Appointment a = Appointment.reserving(patientId, 30L, 100L,
                LocalDateTime.of(2030, 1, 10, 9, 0), LocalDateTime.of(2030, 1, 1, 9, 0));
        ReflectionTestUtils.setField(a, "id", id);
        return a;
    }

    // ---------------------------------------------------------------- 401: no usable proof of identity

    @Test
    void noTokenIs401WithTheSharedErrorFormat() throws Exception {
        mvc.perform(get("/api/v1/appointments"))
                .andExpect(status().isUnauthorized())
                .andExpect(header().string("WWW-Authenticate", "Bearer"))
                .andExpect(jsonPath("$.status").value(401))
                .andExpect(jsonPath("$.error").value("AUTHENTICATION_REQUIRED"));
        verifyNoInteractions(service, queries);
    }

    @Test
    void garbageTokenIs401() throws Exception {
        mvc.perform(get("/api/v1/appointments/1").header("Authorization", "Bearer not-a-jwt"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void tokenSignedWithAnotherKeyIs401() throws Exception {
        String forged = new JwtTokens("another-secret-another-secret-123456789").issue(1, "a@b.test", "ADMIN", 3600);
        mvc.perform(get("/api/v1/appointments").header("Authorization", "Bearer " + forged))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void expiredTokenIs401() throws Exception {
        String expired = tokens.issue(7, "p@b.test", "PATIENT", -60);
        mvc.perform(get("/api/v1/appointments").header("Authorization", "Bearer " + expired))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void notABearerSchemeIs401() throws Exception {
        mvc.perform(get("/api/v1/appointments")
                        .header("Authorization", "Basic " + bearer(7, "PATIENT").substring(7)))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void theInternalServiceTokenDoesNotOpenThePublicApi() throws Exception {
        mvc.perform(get("/api/v1/appointments").header("Authorization", "Bearer " + INTERNAL))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void identityHeadersSentByTheClientAreNotTrusted() throws Exception {
        mvc.perform(get("/api/v1/appointments").header("X-User-Id", "1").header("X-User-Roles", "ADMIN"))
                .andExpect(status().isUnauthorized());
        verifyNoInteractions(service, queries);
    }

    @Test
    void theOldPathIsProtectedToo() throws Exception {
        mvc.perform(get("/api/appointments")).andExpect(status().isUnauthorized());
        mvc.perform(post("/api/appointments").contentType(MediaType.APPLICATION_JSON).content(BOOK_BODY))
                .andExpect(status().isUnauthorized());
    }

    // ---------------------------------------------------------------- 403: known user, not allowed

    @Test
    void doctorCannotBookOnTheVersionedPath() throws Exception {
        mvc.perform(post("/api/v1/appointments").header("Authorization", bearer(30, "DOCTOR"))
                        .contentType(MediaType.APPLICATION_JSON).content(BOOK_BODY))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.status").value(403))
                .andExpect(jsonPath("$.error").value("ACCESS_DENIED"));
        verify(service, never()).book(any(), any(), any());
    }

    @Test
    void doctorCannotBookOnTheOldPathEither() throws Exception {
        mvc.perform(post("/api/appointments").header("Authorization", bearer(30, "DOCTOR"))
                        .contentType(MediaType.APPLICATION_JSON).content(BOOK_BODY))
                .andExpect(status().isForbidden());
        verify(service, never()).book(any(), any(), any());
    }

    @Test
    void anotherPatientsAppointmentIs403() throws Exception {
        when(service.get(any(), eq(5L)))
                .thenThrow(new ForbiddenException("RESOURCE_NOT_OWNED", "You do not have permission to access this resource"));

        mvc.perform(get("/api/v1/appointments/5").header("Authorization", bearer(8, "PATIENT")))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error").value("RESOURCE_NOT_OWNED"));
    }

    @Test
    void patientCannotConfirm() throws Exception {
        when(service.confirm(any(), eq(5L)))
                .thenThrow(new ForbiddenException("RESOURCE_NOT_OWNED", "Only the appointment's doctor or an administrator can do this"));

        mvc.perform(patch("/api/v1/appointments/5/confirm").header("Authorization", bearer(7, "PATIENT")))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error").value("RESOURCE_NOT_OWNED"));
    }

    @Test
    void deadLetterEndpointsAreAdminOnly() throws Exception {
        mvc.perform(get("/api/v1/appointments/outbox/dead").header("Authorization", bearer(7, "PATIENT")))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error").value("ADMIN_ONLY"));
        mvc.perform(patch("/api/v1/appointments/outbox/3/requeue").header("Authorization", bearer(30, "DOCTOR")))
                .andExpect(status().isForbidden());
        verifyNoInteractions(outbox);

        when(outbox.listDead()).thenReturn(List.of());
        mvc.perform(get("/api/v1/appointments/outbox/dead").header("Authorization", bearer(1, "ADMIN")))
                .andExpect(status().isOk());
    }

    // ---------------------------------------------------------------- allowed

    @Test
    void patientBooksAndGetsLocationOfTheNewAppointment() throws Exception {
        when(service.book(any(), eq(100L), any())).thenReturn(appointment(42, 7));

        mvc.perform(post("/api/v1/appointments").header("Authorization", bearer(7, "PATIENT"))
                        .contentType(MediaType.APPLICATION_JSON).content(BOOK_BODY))
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", "/api/v1/appointments/42"))
                .andExpect(jsonPath("$.id").value(42))
                .andExpect(jsonPath("$.patientId").value(7));
    }

    @Test
    void theOldPathStillWorksAndAnswersWithItsOwnLocation() throws Exception {
        when(service.book(any(), eq(100L), any())).thenReturn(appointment(43, 7));

        mvc.perform(post("/api/appointments").header("Authorization", bearer(7, "PATIENT"))
                        .contentType(MediaType.APPLICATION_JSON).content(BOOK_BODY))
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", "/api/appointments/43"));
    }

    @Test
    void identityForTheServiceComesFromTheTokenNotFromClientHeaders() throws Exception {
        when(service.get(any(), eq(5L))).thenReturn(appointment(5, 7));

        // the client claims to be ADMIN 1 in headers, but the token says PATIENT 7: the token wins
        mvc.perform(get("/api/v1/appointments/5").header("Authorization", bearer(7, "PATIENT"))
                        .header("X-User-Id", "1").header("X-User-Roles", "ADMIN"))
                .andExpect(status().isOk());
        verify(service).get(org.mockito.ArgumentMatchers.argThat(
                u -> u.id().equals(7L) && u.roles().equals(java.util.Set.of("PATIENT"))), eq(5L));
    }
}
