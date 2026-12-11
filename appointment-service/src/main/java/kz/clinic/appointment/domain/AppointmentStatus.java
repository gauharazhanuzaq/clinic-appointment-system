package kz.clinic.appointment.domain;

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
