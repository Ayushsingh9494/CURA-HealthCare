package com.cura.prescription.dto;

import com.cura.prescription.entity.ItemSource;
import com.cura.prescription.entity.PrescriptionItem;

import java.math.BigDecimal;
import java.time.Instant;

/** One prescription line. {@code extractedText} shows what OCR originally proposed, unchanged by corrections. */
public record PrescriptionItemResponse(
        Long id,
        String medicineName,
        String genericName,
        String dosage,
        String frequency,
        String duration,
        String instructions,
        ItemSource source,
        BigDecimal confidence,
        boolean confidenceFlagged,
        String extractedText,
        boolean reviewed,
        boolean excluded,
        String reviewedByName,
        Instant reviewedAt
) {
    /** Maps an entity (inside a transaction) to its DTO. */
    public static PrescriptionItemResponse from(PrescriptionItem i) {
        return new PrescriptionItemResponse(i.getId(), i.getMedicineName(), i.getGenericName(), i.getDosage(),
                i.getFrequency(), i.getDuration(), i.getInstructions(), i.getSource(), i.getConfidence(),
                i.isConfidenceFlagged(), i.getExtractedText(), i.isReviewed(), i.isExcluded(),
                PrescriptionResponse.name(i.getReviewedBy()), i.getReviewedAt());
    }
}
