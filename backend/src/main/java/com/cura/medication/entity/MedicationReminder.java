package com.cura.medication.entity;

import com.cura.prescription.entity.PrescriptionItem;
import com.cura.user.entity.User;
import jakarta.persistence.*;

import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.EnumSet;
import java.util.Set;

/**
 * A daily (or selected-weekdays) medication reminder at a local time in the patient's time zone,
 * optionally linked to a line on a verified prescription.
 */
@Entity
@Table(name = "medication_reminders")
public class MedicationReminder {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "patient_id", nullable = false, updatable = false)
    private User patient;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "prescription_item_id", updatable = false)
    private PrescriptionItem prescriptionItem;

    @Column(name = "medicine_name", nullable = false, length = 255)
    private String medicineName;

    @Column(name = "dosage", length = 100)
    private String dosage;

    @Column(name = "instructions", length = 500)
    private String instructions;

    /** Stored as minutes after midnight: a TIME column would be shifted by hibernate.jdbc.time_zone=UTC. */
    @Convert(converter = LocalTimeMinutesConverter.class)
    @Column(name = "reminder_minute", nullable = false)
    private LocalTime reminderTime;

    @Convert(converter = DaysOfWeekConverter.class)
    @Column(name = "days_of_week", length = 27)
    private Set<DayOfWeek> daysOfWeek = EnumSet.noneOf(DayOfWeek.class);

    @Column(name = "timezone", nullable = false, length = 64)
    private String timezone = "Asia/Kolkata";

    @Column(name = "start_date", nullable = false)
    private LocalDate startDate;

    @Column(name = "end_date")
    private LocalDate endDate;

    @Column(name = "is_active", nullable = false)
    private boolean active = true;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt = Instant.now();

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt = Instant.now();

    public MedicationReminder() {
    }

    @PreUpdate
    public void onUpdate() {
        this.updatedAt = Instant.now();
    }

    /** Whether the reminder should fire on this local date (active, within the date range, on a selected weekday). */
    public boolean firesOn(LocalDate date) {
        if (!active || date.isBefore(startDate) || (endDate != null && date.isAfter(endDate))) {
            return false;
        }
        return daysOfWeek == null || daysOfWeek.isEmpty() || daysOfWeek.contains(date.getDayOfWeek());
    }

    /** The instant this reminder occurs on a local date, resolving DST gaps/overlaps like {@link ZonedDateTime#of}. */
    public Instant occurrenceOn(LocalDate date) {
        return ZonedDateTime.of(LocalDateTime.of(date, reminderTime), zone()).toInstant();
    }

    /** The time zone the reminder is interpreted in. */
    public ZoneId zone() {
        return ZoneId.of(timezone);
    }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public User getPatient() { return patient; }
    public void setPatient(User patient) { this.patient = patient; }

    public PrescriptionItem getPrescriptionItem() { return prescriptionItem; }
    public void setPrescriptionItem(PrescriptionItem prescriptionItem) { this.prescriptionItem = prescriptionItem; }

    public String getMedicineName() { return medicineName; }
    public void setMedicineName(String medicineName) { this.medicineName = medicineName; }

    public String getDosage() { return dosage; }
    public void setDosage(String dosage) { this.dosage = dosage; }

    public String getInstructions() { return instructions; }
    public void setInstructions(String instructions) { this.instructions = instructions; }

    public LocalTime getReminderTime() { return reminderTime; }
    public void setReminderTime(LocalTime reminderTime) { this.reminderTime = reminderTime; }

    public Set<DayOfWeek> getDaysOfWeek() { return daysOfWeek; }
    public void setDaysOfWeek(Set<DayOfWeek> daysOfWeek) {
        this.daysOfWeek = daysOfWeek == null || daysOfWeek.isEmpty()
                ? EnumSet.noneOf(DayOfWeek.class) : EnumSet.copyOf(daysOfWeek);
    }

    public String getTimezone() { return timezone; }
    public void setTimezone(String timezone) { this.timezone = timezone; }

    public LocalDate getStartDate() { return startDate; }
    public void setStartDate(LocalDate startDate) { this.startDate = startDate; }

    public LocalDate getEndDate() { return endDate; }
    public void setEndDate(LocalDate endDate) { this.endDate = endDate; }

    public boolean isActive() { return active; }
    public void setActive(boolean active) { this.active = active; }

    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
}
