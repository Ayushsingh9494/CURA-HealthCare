package com.cura.audit.repository;

import com.cura.audit.entity.AuditLog;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

/** Repository for {@link AuditLog}. Append-only by convention: no update or delete paths exist. */
public interface AuditLogRepository extends JpaRepository<AuditLog, Long> {

    /** Most recent entries first. */
    List<AuditLog> findAllByOrderByTimestampDesc(Pageable pageable);

    /** Entries about one resource, most recent first. */
    List<AuditLog> findByResourceTypeAndResourceIdOrderByTimestampDesc(String resourceType, Long resourceId);
}
