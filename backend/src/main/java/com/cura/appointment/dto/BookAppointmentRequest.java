package com.cura.appointment.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

/**
 * Request body for {@code POST /api/v1/appointments}.
 *
 * <p>The appointment type (IN_PERSON / VIDEO) is taken from the slot, never from the client.
 */
public record BookAppointmentRequest(
        @NotNull(message = "slotId is required")
        @Positive(message = "slotId must be positive")
        Long slotId,

        @Size(max = 500, message = "reason must be at most 500 characters")
        String reason,

        @Size(max = 2000, message = "patientNotes must be at most 2000 characters")
        String patientNotes
) {
}
