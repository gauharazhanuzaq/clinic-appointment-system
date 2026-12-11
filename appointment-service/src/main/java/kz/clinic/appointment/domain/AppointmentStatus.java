package kz.clinic.appointment.domain;

/**
 * <pre>
 * RESERVING --slot reserved--> PENDING --doctor/admin confirms--> CONFIRMED --visit done--> COMPLETED
 *     |                           |                                   |
 *     +--reserve failed--> FAILED +-------------cancel---------------+--> CANCELLED
 * </pre>
 * RESERVING is internal: the appointment row exists, the slot reservation is in flight.
 */
public enum AppointmentStatus {
    RESERVING,
    PENDING,
    CONFIRMED,
    CANCELLED,
    COMPLETED,
    FAILED;

    /** Active appointments occupy their slot. */
    public boolean isActive() {
        return this == RESERVING || this == PENDING || this == CONFIRMED;
    }

    /** Only booked (not in-flight, not finished) appointments can be cancelled or rescheduled. */
    public boolean isModifiable() {
        return this == PENDING || this == CONFIRMED;
    }
}
