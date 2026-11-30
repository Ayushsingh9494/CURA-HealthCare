package com.cura.prescription.repository;

import com.cura.prescription.entity.Prescription;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

/** Repository for {@link Prescription}. */
public interface PrescriptionRepository extends JpaRepository<Prescription, Long> {

    /** One prescription with its record (for access checks) and people shown in the response. */
    @EntityGraph(attributePaths = {"record", "record.patient", "record.patient.profile", "record.doctor",
            "record.doctor.user", "record.doctor.user.profile", "createdBy", "createdBy.profile",
            "verifiedBy", "verifiedBy.profile"})
    @Query("SELECT p FROM Prescription p WHERE p.id = :id")
    Optional<Prescription> findByIdWithDetails(@Param("id") Long id);

    /**
     * Loads a prescription with a row-level write lock ({@code SELECT ... FOR UPDATE}) so OCR runs,
     * corrections and verification on the same prescription are serialised.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT p FROM Prescription p WHERE p.id = :id")
    Optional<Prescription> findByIdWithLock(@Param("id") Long id);

    /** Prescriptions on one record, newest first. */
    @EntityGraph(attributePaths = {"record", "record.patient", "record.patient.profile", "record.doctor",
            "record.doctor.user", "record.doctor.user.profile", "createdBy", "createdBy.profile",
            "verifiedBy", "verifiedBy.profile"})
    @Query("SELECT p FROM Prescription p WHERE p.record.id = :recordId ORDER BY p.createdAt DESC")
    List<Prescription> findByRecordIdWithDetails(@Param("recordId") Long recordId);

    /** All prescriptions on a patient's records, newest first. */
    @EntityGraph(attributePaths = {"record", "record.patient", "record.patient.profile", "record.doctor",
            "record.doctor.user", "record.doctor.user.profile", "createdBy", "createdBy.profile",
            "verifiedBy", "verifiedBy.profile"})
    @Query("SELECT p FROM Prescription p WHERE p.record.patient.id = :patientId ORDER BY p.createdAt DESC")
    List<Prescription> findByPatientIdWithDetails(@Param("patientId") Long patientId);

    /** Prescriptions on records written by a doctor (identified by user id), newest first. */
    @EntityGraph(attributePaths = {"record", "record.patient", "record.patient.profile", "record.doctor",
            "record.doctor.user", "record.doctor.user.profile", "createdBy", "createdBy.profile",
            "verifiedBy", "verifiedBy.profile"})
    @Query("SELECT p FROM Prescription p WHERE p.record.doctor.user.id = :userId ORDER BY p.createdAt DESC")
    List<Prescription> findByDoctorUserIdWithDetails(@Param("userId") Long userId);
}
