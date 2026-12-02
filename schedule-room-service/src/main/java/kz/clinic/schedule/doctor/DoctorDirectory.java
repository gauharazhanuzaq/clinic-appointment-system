package kz.clinic.schedule.doctor;

/** Checks that a doctor exists in Identity Service. */
public interface DoctorDirectory {

    /** @throws kz.clinic.common.error.ClinicException if the id is not an existing doctor */
    void requireDoctor(Long doctorId);
}
