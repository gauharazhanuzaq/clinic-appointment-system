package kz.clinic.appointment.service;

import jakarta.persistence.EntityManager;
import jakarta.persistence.EntityManagerFactory;
import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.CriteriaQuery;
import jakarta.persistence.criteria.Predicate;
import jakarta.persistence.criteria.Root;
import kz.clinic.appointment.domain.Appointment;
import kz.clinic.appointment.domain.AppointmentStatus;
import kz.clinic.common.error.ForbiddenException;
import kz.clinic.common.security.CurrentUser;
import org.springframework.orm.jpa.SharedEntityManagerCreator;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/** Filtered listing. The caller's role decides whose appointments are visible. */
@Service
public class AppointmentQueryService {

    public static final int MAX_PAGE_SIZE = 100;

    private final EntityManager em;

    public AppointmentQueryService(EntityManagerFactory entityManagerFactory) {
        this.em = SharedEntityManagerCreator.createSharedEntityManager(entityManagerFactory);
    }

    /**
     * <ul>
     *   <li>ADMIN: any filter.</li>
     *   <li>DOCTOR: always their own appointments (a different doctorId is a 403).</li>
     *   <li>PATIENT: always their own appointments (a different patientId is a 403).</li>
     * </ul>
     * Newest appointment date first. {@code page} is zero-based.
     */
    @Transactional(readOnly = true)
    public List<Appointment> search(CurrentUser actor, Long patientId, Long doctorId, AppointmentStatus status,
                                    LocalDateTime from, LocalDateTime to, int page, int size) {
        if (!actor.hasRole("ADMIN")) {
            if (actor.hasRole("DOCTOR")) {
                requireSelf(actor, doctorId);
                doctorId = actor.id();
            } else if (actor.hasRole("PATIENT")) {
                requireSelf(actor, patientId);
                patientId = actor.id();
            } else {
                throw new ForbiddenException("ROLE_NOT_ALLOWED", "Your role cannot list appointments");
            }
        }
        int safeSize = Math.max(1, Math.min(size, MAX_PAGE_SIZE));
        int safePage = Math.max(0, page);

        CriteriaBuilder cb = em.getCriteriaBuilder();
        CriteriaQuery<Appointment> query = cb.createQuery(Appointment.class);
        Root<Appointment> root = query.from(Appointment.class);
        List<Predicate> filters = new ArrayList<>();
        if (patientId != null) {
            filters.add(cb.equal(root.get("patientId"), patientId));
        }
        if (doctorId != null) {
            filters.add(cb.equal(root.get("doctorId"), doctorId));
        }
        if (status != null) {
            filters.add(cb.equal(root.get("status"), status));
        }
        if (from != null) {
            filters.add(cb.greaterThanOrEqualTo(root.<LocalDateTime>get("appointmentDate"), from));
        }
        if (to != null) {
            filters.add(cb.lessThan(root.<LocalDateTime>get("appointmentDate"), to));
        }
        query.select(root)
                .where(filters.toArray(new Predicate[0]))
                .orderBy(cb.desc(root.get("appointmentDate")), cb.desc(root.get("id")));
        return em.createQuery(query)
                .setFirstResult(safePage * safeSize)
                .setMaxResults(safeSize)
                .getResultList();
    }

    private static void requireSelf(CurrentUser actor, Long requestedId) {
        if (requestedId != null && !requestedId.equals(actor.id())) {
            throw new ForbiddenException("RESOURCE_NOT_OWNED", "You can only list your own appointments");
        }
    }
}
