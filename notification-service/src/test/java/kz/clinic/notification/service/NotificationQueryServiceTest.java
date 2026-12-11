package kz.clinic.notification.service;

import kz.clinic.common.error.ConflictException;
import kz.clinic.common.error.ForbiddenException;
import kz.clinic.common.error.NotFoundException;
import kz.clinic.common.security.CurrentUser;
import kz.clinic.notification.TestEvents;
import kz.clinic.notification.domain.Notification;
import kz.clinic.notification.domain.NotificationStatus;
import kz.clinic.notification.domain.NotificationType;
import kz.clinic.notification.repository.NotificationAttemptRepository;
import kz.clinic.notification.repository.NotificationRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.ArgumentMatchers;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Ownership rules of the read side: who may see and change which notification. */
class NotificationQueryServiceTest {

    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-12-10T04:00:00Z"), ZoneId.of("Asia/Almaty"));
    private static final long PATIENT = 201L;
    private static final long DOCTOR = 301L;

    private final CurrentUser patient = new CurrentUser(PATIENT, Set.of("PATIENT"));
    private final CurrentUser otherPatient = new CurrentUser(999L, Set.of("PATIENT"));
    private final CurrentUser doctor = new CurrentUser(DOCTOR, Set.of("DOCTOR"));
    private final CurrentUser otherDoctor = new CurrentUser(998L, Set.of("DOCTOR"));
    private final CurrentUser admin = new CurrentUser(1L, Set.of("ADMIN"));

    private NotificationRepository notifications;
    private NotificationAttemptRepository attempts;
    private NotificationQueryService service;

    @BeforeEach
    void setUp() {
        notifications = mock(NotificationRepository.class);
        attempts = mock(NotificationAttemptRepository.class);
        service = new NotificationQueryService(notifications, attempts, CLOCK);
    }

    private Notification sent() {
        Notification n = Notification.fromEvent(TestEvents.created("evt-1"), NotificationType.BOOKED, LocalDateTime.now(CLOCK));
        n.recordDelivery(true, null, 3, LocalDateTime.now(CLOCK));
        return n;
    }

    @SuppressWarnings("unchecked")
    private Page<Notification> search(CurrentUser actor, Long patientId, Long doctorId, int size) {
        return service.search(actor, patientId, doctorId, null, null, null, null, null, 0, size);
    }

    // ---------------------------------------------------------------- search

    @Test
    void patientSearchingForSomeoneElseGets403() {
        assertThatThrownBy(() -> search(patient, 999L, null, 20))
                .isInstanceOf(ForbiddenException.class)
                .extracting("code").isEqualTo("RESOURCE_NOT_OWNED");
    }

    @Test
    void doctorSearchingForAnotherDoctorGets403() {
        assertThatThrownBy(() -> search(doctor, null, 998L, 20)).isInstanceOf(ForbiddenException.class);
    }

    @Test
    void patientSearchIsAllowedForTheirOwnId() {
        when(notifications.findAll(ArgumentMatchers.<Specification<Notification>>any(), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(sent())));

        assertThat(search(patient, PATIENT, null, 20).getTotalElements()).isEqualTo(1);
        assertThat(search(patient, null, null, 20).getTotalElements()).isEqualTo(1);
    }

    @Test
    void pageSizeIsCappedAndNegativePagesAreFixed() {
        when(notifications.findAll(ArgumentMatchers.<Specification<Notification>>any(), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of()));

        service.search(admin, null, null, null, null, null, null, null, -3, 10_000);

        ArgumentCaptor<Pageable> captor = ArgumentCaptor.forClass(Pageable.class);
        verify(notifications).findAll(ArgumentMatchers.<Specification<Notification>>any(), captor.capture());
        assertThat(captor.getValue().getPageSize()).isEqualTo(NotificationQueryService.MAX_PAGE_SIZE);
        assertThat(captor.getValue().getPageNumber()).isZero();
    }

    // ---------------------------------------------------------------- get / attempts

    @Test
    void addresseeDoctorAndAdminCanReadOthersCannot() {
        Notification n = sent();
        when(notifications.findById(5L)).thenReturn(Optional.of(n));

        assertThat(service.get(patient, 5L)).isSameAs(n);
        assertThat(service.get(doctor, 5L)).isSameAs(n);
        assertThat(service.get(admin, 5L)).isSameAs(n);
        assertThatThrownBy(() -> service.get(otherPatient, 5L)).isInstanceOf(ForbiddenException.class);
        assertThatThrownBy(() -> service.get(otherDoctor, 5L)).isInstanceOf(ForbiddenException.class);
    }

    @Test
    void unknownNotificationIs404() {
        when(notifications.findById(5L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.get(admin, 5L)).isInstanceOf(NotFoundException.class);
        assertThatThrownBy(() -> service.attempts(admin, 5L)).isInstanceOf(NotFoundException.class);
    }

    @Test
    void attemptsAreProtectedByTheSameOwnershipRule() {
        when(notifications.findById(5L)).thenReturn(Optional.of(sent()));
        when(attempts.findByNotification_IdOrderByAttemptNoAsc(5L)).thenReturn(List.of());

        assertThat(service.attempts(patient, 5L)).isEmpty();
        assertThatThrownBy(() -> service.attempts(otherPatient, 5L)).isInstanceOf(ForbiddenException.class);
    }

    // ---------------------------------------------------------------- read marker

    @Test
    void onlyTheAddresseeOrAnAdminCanMarkAsRead() {
        Notification n = sent();
        when(notifications.findById(5L)).thenReturn(Optional.of(n));

        assertThatThrownBy(() -> service.markRead(otherPatient, 5L)).isInstanceOf(ForbiddenException.class);
        assertThatThrownBy(() -> service.markRead(doctor, 5L)).isInstanceOf(ForbiddenException.class);
        assertThat(n.getReadAt()).isNull();

        service.markRead(patient, 5L);

        assertThat(n.getReadAt()).isEqualTo(LocalDateTime.of(2026, 12, 10, 9, 0));
    }

    @Test
    void anUndeliveredNotificationCannotBeRead() {
        Notification pending = Notification.fromEvent(TestEvents.created("evt-2"), NotificationType.BOOKED, LocalDateTime.now(CLOCK));
        when(notifications.findById(5L)).thenReturn(Optional.of(pending));

        assertThatThrownBy(() -> service.markRead(patient, 5L)).isInstanceOf(ConflictException.class);
    }

    // ---------------------------------------------------------------- summary

    @Test
    void summaryIsAdminOnlyAndListsEveryStatus() {
        NotificationRepository.StatusCount sentRow = mock(NotificationRepository.StatusCount.class);
        when(sentRow.getStatus()).thenReturn(NotificationStatus.SENT);
        when(sentRow.getTotal()).thenReturn(7L);
        when(notifications.countGroupedByStatus()).thenReturn(List.of(sentRow));

        assertThatThrownBy(() -> service.summary(patient)).isInstanceOf(ForbiddenException.class);

        Map<NotificationStatus, Long> summary = service.summary(admin);
        assertThat(summary).containsEntry(NotificationStatus.SENT, 7L)
                .containsEntry(NotificationStatus.PENDING, 0L)
                .containsEntry(NotificationStatus.FAILED, 0L);
    }
}
