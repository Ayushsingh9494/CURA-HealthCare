package com.cura.prescription.dto;

import com.cura.prescription.entity.VerificationStatus;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * Body for {@code PUT /prescriptions/{id}/verify}: the doctor's explicit decision.
 * {@code VERIFIED} locks the prescription; {@code FLAGGED} marks it as problematic (notes required) and keeps it editable.
 */
public record VerifyRequest(
        @NotNull(message = "status is required")
        VerificationStatus status,

        @Size(max = 2000, message = "notes must be at most 2000 characters")
        String notes
) {
}
