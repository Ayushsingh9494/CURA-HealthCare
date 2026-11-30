package com.cura.emr.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;

/**
 * Request body for {@code POST /api/v1/records} (doctor only).
 *
 * <p>The patient and doctor are derived from the appointment server-side, never from the client.
 */
public record CreateRecordRequest(
        @NotNull(message = "appointmentId is required")
        @Positive(message = "appointmentId must be positive")
        Long appointmentId,

        @NotBlank(message = "title is required")
        @Size(max = 200, message = "title must be at most 200 characters")
        String title,

        @Size(max = 2000, message = "diagnosis must be at most 2000 characters")
        String diagnosis,

        @Size(max = 10000, message = "clinicalNotes must be at most 10000 characters")
        String clinicalNotes,

        LocalDate followUpDate,

        boolean confidential
) {
}
