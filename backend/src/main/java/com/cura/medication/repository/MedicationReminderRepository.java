package com.cura.medication.repository;

import com.cura.medication.entity.MedicationReminder;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.List;

/** Repository for {@link MedicationReminder}. */
public interface MedicationReminderRepository extends JpaRepository<MedicationReminder, Long> {

    /** A patient's reminders, active first, then by time of day. */
    @EntityGraph(attributePaths = {"prescriptionItem", "prescriptionItem.prescription"})
    @Query("SELECT r FROM MedicationReminder r WHERE r.patient.id = :patientId "
            + "ORDER BY r.active DESC, r.reminderTime ASC, r.id ASC")
    List<MedicationReminder> findByPatientId(@Param("patientId") Long patientId);

    /**
     * Candidates for the scheduler: active reminders whose range has not ended before {@code earliest}
     * (the day-of-week and exact-time checks happen in Java, per reminder time zone).
     */
    @Query("SELECT r FROM MedicationReminder r WHERE r.active = true "
            + "AND r.startDate <= :latest AND (r.endDate IS NULL OR r.endDate >= :earliest)")
    List<MedicationReminder> findSchedulable(@Param("earliest") LocalDate earliest, @Param("latest") LocalDate latest);
}
