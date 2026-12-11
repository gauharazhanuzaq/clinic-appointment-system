package kz.clinic.notification.web;

import kz.clinic.common.error.ForbiddenException;
import kz.clinic.common.error.NotFoundException;
import kz.clinic.common.security.DownstreamSecurityFilter;
import kz.clinic.common.security.JwtTokens;
import kz.clinic.common.web.GlobalExceptionHandler;
import kz.clinic.notification.TestEvents;
import kz.clinic.notification.domain.Notification;
import kz.clinic.notification.domain.NotificationType;
import kz.clinic.notification.service.NotificationQueryService;
import kz.clinic.notification.service.NotificationService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.time.LocalDateTime;
import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Controller slice: the real shared JWT filter (401) and the shared error format run in front of the controller;
 * the services are mocks that decide ownership (403) and existence (404).
 */
@WebMvcTest(NotificationController.class)
@Import(GlobalExceptionHandler.class)
class NotificationControllerTest {

    private static final String SECRET = "test-only-jwt-secret-12345678901234567890";
    private static final String INTERNAL = "test-only-internal-token-12345678901234567890";

    @TestConfiguration
    static class SecurityConfig {
        @Bean
        DownstreamSecurityFilter downstreamSecurityFilter() {
            return new DownstreamSecurityFilter(SECRET, INTERNAL);
        }
    }

    @Autowired MockMvc mvc;
    @MockitoBean NotificationQueryService queries;
    @MockitoBean NotificationService notifications;

    private final JwtTokens tokens = new JwtTokens(SECRET);
    private Notification notification;

    @BeforeEach
    void setUp() {
        notification = Notification.fromEvent(TestEvents.created("evt-1"), NotificationType.BOOKED,
                LocalDateTime.of(2026, 12, 10, 9, 0));
        notification.recordDelivery(true, null, 3, LocalDateTime.of(2026, 12, 10, 9, 0));
    }

    private String bearer(long id, String role) {
        return "Bearer " + tokens.issue(id, "user" + id + "@example.test", role, 3600);
    }

    // ---------------------------------------------------------------- 401

    @Test
    void noTokenIs401WithTheSharedErrorFormat() throws Exception {
        mvc.perform(get("/api/v1/notifications"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401))
                .andExpect(jsonPath("$.error").value("AUTHENTICATION_REQUIRED"));
    }

    @Test
    void invalidTokenIs401() throws Exception {
        mvc.perform(get("/api/v1/notifications/5").header("Authorization", "Bearer not-a-jwt"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void identityHeadersFromTheClientAreNotTrusted() throws Exception {
        mvc.perform(get("/api/v1/notifications").header("X-User-Id", "1").header("X-User-Roles", "ADMIN"))
                .andExpect(status().isUnauthorized());
    }

    // ---------------------------------------------------------------- 200

    @Test
    void patientListsTheirNotifications() throws Exception {
        when(queries.search(any(), any(), any(), any(), any(), any(), any(), any(), anyInt(), anyInt()))
                .thenReturn(new PageImpl<>(List.of(notification), PageRequest.of(0, 20), 1));

        mvc.perform(get("/api/v1/notifications").header("Authorization", bearer(201, "PATIENT")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].type").value("BOOKED"))
                .andExpect(jsonPath("$.content[0].status").value("SENT"))
                .andExpect(jsonPath("$.content[0].patientId").value(201));
    }

    @Test
    void attemptsAreListedOldestFirst() throws Exception {
        when(queries.attempts(any(), eq(5L))).thenReturn(notification.getAttempts());

        mvc.perform(get("/api/v1/notifications/5/attempts").header("Authorization", bearer(201, "PATIENT")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].attemptNo").value(1))
                .andExpect(jsonPath("$[0].success").value(true));
    }

    @Test
    void patientMarksTheirNotificationAsRead() throws Exception {
        when(queries.markRead(any(), eq(5L))).thenReturn(notification);

        mvc.perform(patch("/api/v1/notifications/5/read").header("Authorization", bearer(201, "PATIENT")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.type").value("BOOKED"));
    }

    @Test
    void adminRetriesAFailedNotification() throws Exception {
        when(notifications.retry(5L)).thenReturn(notification);

        mvc.perform(post("/api/v1/notifications/5/retry").header("Authorization", bearer(1, "ADMIN")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("SENT"));
    }

    // ---------------------------------------------------------------- 403

    @Test
    void anotherPatientsNotificationIs403() throws Exception {
        when(queries.get(any(), eq(5L)))
                .thenThrow(new ForbiddenException("RESOURCE_NOT_OWNED", "You do not have permission to access this notification"));

        mvc.perform(get("/api/v1/notifications/5").header("Authorization", bearer(999, "PATIENT")))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error").value("RESOURCE_NOT_OWNED"));
    }

    @Test
    void listingSomeoneElsesNotificationsIs403() throws Exception {
        when(queries.search(any(), eq(201L), any(), any(), any(), any(), any(), any(), anyInt(), anyInt()))
                .thenThrow(new ForbiddenException("RESOURCE_NOT_OWNED", "You can only list your own notifications"));

        mvc.perform(get("/api/v1/notifications").param("patientId", "201").header("Authorization", bearer(999, "PATIENT")))
                .andExpect(status().isForbidden());
    }

    @Test
    void retryByAPatientIs403AndNothingIsRetried() throws Exception {
        doThrow(new ForbiddenException("ADMIN_ONLY", "Only administrators can do this")).when(queries).requireAdmin(any());

        mvc.perform(post("/api/v1/notifications/5/retry").header("Authorization", bearer(201, "PATIENT")))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error").value("ADMIN_ONLY"));

        verify(notifications, never()).retry(any());
    }

    @Test
    void summaryByAPatientIs403() throws Exception {
        when(queries.summary(any())).thenThrow(new ForbiddenException("ADMIN_ONLY", "Only administrators can do this"));

        mvc.perform(get("/api/v1/notifications/summary").header("Authorization", bearer(201, "PATIENT")))
                .andExpect(status().isForbidden());
    }

    // ---------------------------------------------------------------- 400 / 404

    @Test
    void unknownStatusFilterIs400() throws Exception {
        mvc.perform(get("/api/v1/notifications").param("status", "BOGUS").header("Authorization", bearer(1, "ADMIN")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("MALFORMED_REQUEST"));
    }

    @Test
    void unknownNotificationIs404() throws Exception {
        when(queries.get(any(), eq(404L)))
                .thenThrow(new NotFoundException("NOTIFICATION_NOT_FOUND", "Notification 404 not found"));

        mvc.perform(get("/api/v1/notifications/404").header("Authorization", bearer(1, "ADMIN")))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error").value("NOTIFICATION_NOT_FOUND"));
    }
}
