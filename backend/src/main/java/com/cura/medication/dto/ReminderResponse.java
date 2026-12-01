package com.cura.medication.dto;

import com.cura.audit.AuditableResource;
import com.cura.medication.entity.MedicationReminder;

import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;

/**
 * A reminder as shown to its patient.
 *
 * @param nextDueAt next time it will fire, or null if inactive or past its end date
 * @param lastSentAt most recent successful delivery, or null
 */
public record ReminderResponse(
        Long id,
        Long prescriptionItemId,
        Long prescriptionId,
        String medicineName,
        String dosage,
        String instructions,
        LocalTime reminderTime,
        List<DayOfWeek> daysOfWeek,
        String timezone,
        LocalDate startDate,
        LocalDate endDate,
        boolean active,
        Instant nextDueAt,
        Instant lastSentAt,
        Instant createdAt
) implements AuditableResource {

    /** Maps an entity (inside a transaction) to its DTO. */
    public static ReminderResponse from(MedicationReminder r, Instant nextDueAt, Instant lastSentAt) {
        var item = r.getPrescriptionItem();
        return new ReminderResponse(
                r.getId(),
                item != null ? item.getId() : null,
                item != null ? item.getPrescription().getId() : null,
                r.getMedicineName(),
                r.getDosage(),
                r.getInstructions(),
                r.getReminderTime(),
                r.getDaysOfWeek().stream().sorted().toList(),
                r.getTimezone(),
                r.getStartDate(),
                r.getEndDate(),
                r.isActive(),
                nextDueAt,
                lastSentAt,
                r.getCreatedAt());
    }

    @Override
    public Long auditResourceId() {
        return id;
    }
}
