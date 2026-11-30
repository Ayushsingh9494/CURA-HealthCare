package com.cura.audit;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Marks a service method whose every call must be written to {@code audit_logs}.
 *
 * <p>The resource id is taken from the return value if it implements {@link AuditableResource};
 * otherwise from the method argument at {@link #idArg()} (if set). Successful calls are logged as
 * {@code SUCCESS}; calls refused with an access-denied exception are logged as {@code DENIED}.
 */
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
@Documented
public @interface Audited {

    /** Action name, e.g. {@code RECORD_READ}. */
    String action();

    /** Resource type, e.g. {@code MEDICAL_RECORD}. */
    String resourceType();

    /** Index of a {@code Long} argument holding the resource id, or -1 for none. */
    int idArg() default -1;
}
