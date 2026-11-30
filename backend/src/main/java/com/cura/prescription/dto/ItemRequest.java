package com.cura.prescription.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * Body for adding a manual item ({@code POST /prescriptions/{id}/items}) or correcting / confirming an item
 * ({@code PUT /prescriptions/{id}/items/{itemId}}). Saving an item marks it reviewed by the doctor.
 * {@code excluded = true} rejects the line (kept for history, not part of the verified list); it is ignored when adding.
 */
public record ItemRequest(
        @NotBlank(message = "medicineName is required")
        @Size(max = 255, message = "medicineName must be at most 255 characters")
        String medicineName,

        @Size(max = 100, message = "dosage must be at most 100 characters")
        String dosage,

        @Size(max = 100, message = "frequency must be at most 100 characters")
        String frequency,

        @Size(max = 100, message = "duration must be at most 100 characters")
        String duration,

        @Size(max = 1000, message = "instructions must be at most 1000 characters")
        String instructions,

        boolean excluded
) {
}
