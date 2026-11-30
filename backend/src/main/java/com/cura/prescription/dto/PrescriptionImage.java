package com.cura.prescription.dto;

import com.cura.audit.AuditableResource;
import org.springframework.core.io.Resource;

/** The original prescription image, ready to stream to an authorised reader. */
public record PrescriptionImage(
        Long id,
        Resource resource,
        String contentType,
        String originalFilename,
        long sizeBytes
) implements AuditableResource {

    @Override
    public Long auditResourceId() {
        return id;
    }
}
