package com.cura.appointment.repository;

import com.cura.appointment.entity.Appointment;
import com.cura.appointment.entity.AppointmentStatus;
import java.util.Collection;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

/** Repository for {@link Appointment}. */
public interface AppointmentRepository extends JpaRepository<Appointment, Long> {

    /** A patient's appointments, soonest slot first. */
    @EntityGraph(attributePaths = {
            "patient", "patient.profile", "doctor", "doctor.user", "doctor.user.profile", "doctor.hospital", "slot"})
    @Query("SELECT a FROM Appointment a WHERE a.patient.id = :patientId ORDER BY a.slot.startTime ASC")
    List<Appointment> findByPatientIdWithDetails(@Param("patientId") Long patientId);

    /** A doctor's appointments, soonest slot first. */
    @EntityGraph(attributePaths = {
            "patient", "patient.profile", "doctor", "doctor.user", "doctor.user.profile", "doctor.hospital", "slot"})
    @Query("SELECT a FROM Appointment a WHERE a.doctor.id = :doctorId ORDER BY a.slot.startTime ASC")
    List<Appointment> findByDoctorIdWithDetails(@Param("doctorId") Long doctorId);

    /**
     * Loads an appointment and takes a row-level write lock on it ({@code SELECT ... FOR UPDATE}),
     * so concurrent status changes (e.g. two cancellations) are serialised.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT a FROM Appointment a WHERE a.id = :id")
    Optional<Appointment> findByIdWithLock(@Param("id") Long id);

    /** One appointment with all associations needed for the response DTO. */
    @EntityGraph(attributePaths = {
            "patient", "patient.profile", "doctor", "doctor.user", "doctor.user.profile", "doctor.hospital", "slot"})
    @Query("SELECT a FROM Appointment a WHERE a.id = :id")
    Optional<Appointment> findByIdWithDetails(@Param("id") Long id);

    /** Whether any appointment (in any status, including cancelled) references the slot. */
    boolean existsBySlotId(Long slotId);

    /** Whether the doctor has an appointment with the patient in one of the given statuses (care relationship). */
    boolean existsByDoctorIdAndPatientIdAndStatusIn(Long doctorId, Long patientId, Collection<AppointmentStatus> statuses);
}
