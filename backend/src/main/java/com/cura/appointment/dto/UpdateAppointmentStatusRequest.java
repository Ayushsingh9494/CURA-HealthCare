package com.cura.appointment.dto;

import com.cura.appointment.entity.AppointmentStatus;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * Request body for {@code PUT /api/v1/appointments/{id}/status} (doctor only).
 *
 * <p>Allowed targets are {@code CONFIRMED}, {@code COMPLETED} and {@code NO_SHOW};
 * cancellation has its own endpoint because it also releases the slot.
 */
public record UpdateAppointmentStatusRequest(
        @NotNull(message = "status is required")
        AppointmentStatus status,

        @Size(max = 2000, message = "doctorNotes must be at most 2000 characters")
        String doctorNotes
) {
}
