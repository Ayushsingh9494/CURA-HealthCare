package com.cura.emr.repository;

import com.cura.emr.entity.MedicalRecord;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

/** Repository for {@link MedicalRecord}. */
public interface MedicalRecordRepository extends JpaRepository<MedicalRecord, Long> {

    /** One record with everything the response DTO needs. */
    @EntityGraph(attributePaths = {"patient", "patient.profile", "doctor", "doctor.user", "doctor.user.profile", "appointment", "appointment.slot"})
    @Query("SELECT r FROM MedicalRecord r WHERE r.id = :id")
    Optional<MedicalRecord> findByIdWithDetails(@Param("id") Long id);

    /** All of a patient's records, newest first. */
    @EntityGraph(attributePaths = {"patient", "patient.profile", "doctor", "doctor.user", "doctor.user.profile", "appointment", "appointment.slot"})
    @Query("SELECT r FROM MedicalRecord r WHERE r.patient.id = :patientId ORDER BY r.createdAt DESC")
    List<MedicalRecord> findByPatientIdWithDetails(@Param("patientId") Long patientId);

    /** Records written by a doctor, newest first. */
    @EntityGraph(attributePaths = {"patient", "patient.profile", "doctor", "doctor.user", "doctor.user.profile", "appointment", "appointment.slot"})
    @Query("SELECT r FROM MedicalRecord r WHERE r.doctor.id = :doctorId ORDER BY r.createdAt DESC")
    List<MedicalRecord> findByDoctorIdWithDetails(@Param("doctorId") Long doctorId);

    /**
     * A patient's records that a given doctor may see: the doctor's own records plus
     * the patient's non-confidential records. Newest first.
     */
    @EntityGraph(attributePaths = {"patient", "patient.profile", "doctor", "doctor.user", "doctor.user.profile", "appointment", "appointment.slot"})
    @Query("SELECT r FROM MedicalRecord r LEFT JOIN r.doctor d WHERE r.patient.id = :patientId "
            + "AND (r.confidential = false OR d.id = :doctorId) ORDER BY r.createdAt DESC")
    List<MedicalRecord> findVisibleToDoctor(@Param("patientId") Long patientId, @Param("doctorId") Long doctorId);
}
