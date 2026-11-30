package com.cura.emr.dto;

import com.cura.audit.AuditableResource;
import com.cura.emr.entity.AttachmentType;
import com.cura.emr.entity.RecordAttachment;
import com.cura.user.entity.UserProfile;

import java.time.Instant;

/** Attachment metadata. The storage path is deliberately not exposed. */
public record AttachmentResponse(
        Long id,
        Long recordId,
        String originalFilename,
        String contentType,
        long fileSizeBytes,
        AttachmentType attachmentType,
        Long uploadedById,
        String uploadedByName,
        Instant uploadedAt
) implements AuditableResource {

    /** Maps an entity (inside a transaction) to its DTO. */
    public static AttachmentResponse from(RecordAttachment a) {
        UserProfile p = a.getUploadedBy().getProfile();
        return new AttachmentResponse(
                a.getId(),
                a.getRecord().getId(),
                a.getOriginalFilename(),
                a.getContentType(),
                a.getFileSizeBytes(),
                a.getAttachmentType(),
                a.getUploadedBy().getId(),
                p != null ? (p.getFirstName() + " " + p.getLastName()).trim() : null,
                a.getUploadedAt());
    }

    @Override
    public Long auditResourceId() {
        return id;
    }
}
