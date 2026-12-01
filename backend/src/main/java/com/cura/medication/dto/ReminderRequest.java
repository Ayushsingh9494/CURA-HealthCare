package com.cura.medication.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.Set;

/**
 * Body for creating ({@code POST /reminders}) or updating ({@code PUT /reminders/{id}}) a reminder.
 *
 * <ul>
 *   <li>{@code prescriptionItemId}: optional; must be a line on the patient's own VERIFIED prescription.
 *       The medicine name and dosage are then copied from it. Ignored on update (the link cannot change).</li>
 *   <li>{@code medicineName}: required for standalone reminders.</li>
 *   <li>{@code daysOfWeek}: empty or null = every day.</li>
 *   <li>{@code timezone}: IANA zone (e.g. {@code Asia/Kolkata}); defaults to Asia/Kolkata.</li>
 *   <li>{@code startDate}: defaults to today in that zone.</li>
 *   <li>{@code active}: update only; null keeps the current value.</li>
 * </ul>
 */
public record ReminderRequest(
        @Positive(message = "prescriptionItemId must be positive")
        Long prescriptionItemId,

        @Size(max = 255, message = "medicineName must be at most 255 characters")
        String medicineName,

        @Size(max = 100, message = "dosage must be at most 100 characters")
        String dosage,

        @Size(max = 500, message = "instructions must be at most 500 characters")
        String instructions,

        @NotNull(message = "reminderTime is required")
        LocalTime reminderTime,

        Set<DayOfWeek> daysOfWeek,

        @Size(max = 64, message = "timezone must be at most 64 characters")
        String timezone,

        LocalDate startDate,

        LocalDate endDate,

        Boolean active
) {
}
