package com.cura.prescription.dto;

import com.cura.audit.AuditableResource;
import com.cura.prescription.entity.OcrStatus;
import com.cura.prescription.entity.Prescription;
import com.cura.prescription.entity.PrescriptionItem;
import com.cura.prescription.entity.VerificationStatus;
import com.cura.user.entity.User;
import com.cura.user.entity.UserProfile;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

/**
 * Prescription as returned to an authorised reader.
 *
 * <p>When {@code itemsHidden} is true (a patient viewing a prescription that is not yet VERIFIED), {@code items}
 * and {@code ocrRawText} are omitted: unverified AI output is never presented to patients as their medication list.
 */
public record PrescriptionResponse(
        Long id,
        Long recordId,
        String recordTitle,
        Long patientId,
        String patientName,
        Long doctorUserId,
        String doctorName,
        String createdByName,
        boolean hasImage,
        String originalFilename,
        String imageContentType,
        String notes,
        OcrStatus ocrStatus,
        String ocrProvider,
        BigDecimal ocrConfidence,
        String ocrRawText,
        String ocrError,
        Instant ocrCompletedAt,
        VerificationStatus verificationStatus,
        String verifiedByName,
        Instant verifiedAt,
        String verificationNotes,
        boolean itemsHidden,
        List<PrescriptionItemResponse> items,
        int itemCount,
        int pendingReviewCount,
        Instant createdAt,
        Instant updatedAt
) implements AuditableResource {

    /**
     * Maps an entity (inside a transaction) to its DTO.
     *
     * @param items     the prescription's items
     * @param hideItems true to withhold items and raw OCR text (patient view of an unverified prescription)
     */
    public static PrescriptionResponse from(Prescription p, List<PrescriptionItem> items, boolean hideItems) {
        var record = p.getRecord();
        var doctor = record.getDoctor();
        int pending = (int) items.stream().filter(i -> i.isConfidenceFlagged() && !i.isReviewed()).count();
        return new PrescriptionResponse(
                p.getId(),
                record.getId(),
                record.getTitle(),
                record.getPatient().getId(),
                name(record.getPatient()),
                doctor != null ? doctor.getUser().getId() : null,
                doctor != null ? "Dr. " + name(doctor.getUser()) : null,
                name(p.getCreatedBy()),
                p.hasImage(),
                p.getOriginalFilename(),
                p.getImageContentType(),
                p.getNotes(),
                p.getOcrStatus(),
                p.getOcrProvider(),
                p.getOcrConfidence(),
                hideItems ? null : p.getOcrRawText(),
                p.getOcrError(),
                p.getOcrCompletedAt(),
                p.getVerificationStatus(),
                name(p.getVerifiedBy()),
                p.getVerifiedAt(),
                p.getVerificationNotes(),
                hideItems,
                hideItems ? List.of() : items.stream().map(PrescriptionItemResponse::from).toList(),
                items.size(),
                pending,
                p.getCreatedAt(),
                p.getUpdatedAt());
    }

    static String name(User u) {
        if (u == null) {
            return null;
        }
        UserProfile p = u.getProfile();
        return p != null ? (p.getFirstName() + " " + p.getLastName()).trim() : u.getEmail();
    }

    @Override
    public Long auditResourceId() {
        return id;
    }
}
