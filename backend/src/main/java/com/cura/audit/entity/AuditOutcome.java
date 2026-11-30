package com.cura.audit.entity;

/** Result of an audited operation. */
public enum AuditOutcome {
    /** The operation completed. */
    SUCCESS,
    /** The caller was refused access. */
    DENIED
}
