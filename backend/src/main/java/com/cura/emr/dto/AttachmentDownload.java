package com.cura.emr.dto;

import com.cura.audit.AuditableResource;
import org.springframework.core.io.Resource;

/** A file ready to stream back to an authorised caller. */
public record AttachmentDownload(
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
