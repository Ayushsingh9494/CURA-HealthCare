package com.cura.audit;

/**
 * Implemented by service results that identify the resource an {@link Audited} call touched,
 * so the audit aspect can record its id without knowing the DTO type.
 */
public interface AuditableResource {

    /** Id of the audited resource. */
    Long auditResourceId();
}
