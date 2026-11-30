package com.cura.audit.service;

import com.cura.audit.entity.AuditLog;
import com.cura.audit.entity.AuditOutcome;
import com.cura.audit.repository.AuditLogRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;

/**
 * Writes audit entries. Each entry is saved in its own transaction ({@code REQUIRES_NEW}) so that
 * denied attempts are kept even when the business transaction rolls back, and an audit failure
 * never breaks the request it describes.
 */
@Service
public class AuditService {

    private static final Logger log = LoggerFactory.getLogger(AuditService.class);

    private final AuditLogRepository repository;
    private final Clock clock;

    public AuditService(AuditLogRepository repository, Clock clock) {
        this.repository = repository;
        this.clock = clock;
    }

    /**
     * Records one audited operation.
     *
     * @param userId       acting user, or null if unauthenticated
     * @param action       e.g. {@code RECORD_READ}
     * @param resourceType e.g. {@code MEDICAL_RECORD}
     * @param resourceId   affected resource id, or null (e.g. list operations)
     * @param outcome      SUCCESS or DENIED
     * @param request      HTTP request metadata, or null outside a web request
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void record(Long userId, String action, String resourceType, Long resourceId,
                       AuditOutcome outcome, RequestInfo request) {
        try {
            AuditLog entry = new AuditLog();
            entry.setUserId(userId);
            entry.setAction(action);
            entry.setResourceType(resourceType);
            entry.setResourceId(resourceId);
            entry.setOutcome(outcome);
            entry.setTimestamp(Instant.now(clock));
            if (request != null) {
                entry.setIpAddress(truncate(request.ipAddress(), 45));
                entry.setUserAgent(truncate(request.userAgent(), 500));
                entry.setRequestMethod(truncate(request.method(), 10));
                entry.setRequestPath(truncate(request.path(), 500));
            }
            repository.save(entry);
        } catch (RuntimeException e) {
            // Never fail the user's request because auditing failed; log identifiers only.
            log.error("Failed to write audit entry action={} resourceType={} resourceId={}",
                    action, resourceType, resourceId, e);
        }
    }

    private static String truncate(String s, int max) {
        return s == null || s.length() <= max ? s : s.substring(0, max);
    }

    /** HTTP request metadata captured for an audit entry. */
    public record RequestInfo(String ipAddress, String userAgent, String method, String path) {
    }
}
