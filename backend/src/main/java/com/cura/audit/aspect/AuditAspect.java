package com.cura.audit.aspect;

import com.cura.audit.AuditableResource;
import com.cura.audit.Audited;
import com.cura.audit.entity.AuditOutcome;
import com.cura.audit.service.AuditService;
import com.cura.audit.service.AuditService.RequestInfo;
import com.cura.auth.security.UserPrincipal;
import jakarta.servlet.http.HttpServletRequest;
import java.lang.reflect.Method;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.aspectj.lang.reflect.MethodSignature;
import org.springframework.aop.support.AopUtils;
import org.springframework.core.annotation.AnnotationUtils;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.context.request.RequestAttributes;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

/**
 * Writes an audit entry around every {@link Audited} service method.
 *
 * <p>Runs outside the method's transaction (highest precedence), so a SUCCESS entry is only written
 * after the business transaction has committed, and DENIED attempts are captured too.
 * Other failures (validation, not found) are not audited: no data was disclosed or changed.
 */
@Aspect
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class AuditAspect {

    private final AuditService auditService;

    public AuditAspect(AuditService auditService) {
        this.auditService = auditService;
    }

    @Around("@annotation(com.cura.audit.Audited)")
    public Object audit(ProceedingJoinPoint pjp) throws Throwable {
        Audited audited = annotationOf(pjp);
        Long userId = currentUserId();
        RequestInfo request = currentRequest();
        Long argId = argumentId(pjp.getArgs(), audited.idArg());

        Object result;
        try {
            result = pjp.proceed();
        } catch (com.cura.common.exception.AccessDeniedException
                 | org.springframework.security.access.AccessDeniedException e) {
            auditService.record(userId, audited.action(), audited.resourceType(), argId, AuditOutcome.DENIED, request);
            throw e;
        }

        Long resourceId = result instanceof AuditableResource r ? r.auditResourceId() : argId;
        auditService.record(userId, audited.action(), audited.resourceType(), resourceId, AuditOutcome.SUCCESS, request);
        return result;
    }

    /** Reads {@link Audited} from the target's implementation method (handles class-based proxies). */
    private static Audited annotationOf(ProceedingJoinPoint pjp) {
        Method method = ((MethodSignature) pjp.getSignature()).getMethod();
        Method specific = AopUtils.getMostSpecificMethod(method, pjp.getTarget().getClass());
        Audited audited = AnnotationUtils.findAnnotation(specific, Audited.class);
        return audited != null ? audited : AnnotationUtils.findAnnotation(method, Audited.class);
    }

    private static Long argumentId(Object[] args, int index) {
        if (index < 0 || index >= args.length) {
            return null;
        }
        return args[index] instanceof Long id ? id : null;
    }

    private static Long currentUserId() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        return auth != null && auth.getPrincipal() instanceof UserPrincipal p ? p.getId() : null;
    }

    private static RequestInfo currentRequest() {
        RequestAttributes attrs = RequestContextHolder.getRequestAttributes();
        if (!(attrs instanceof ServletRequestAttributes sra)) {
            return null;
        }
        HttpServletRequest req = sra.getRequest();
        return new RequestInfo(req.getRemoteAddr(), req.getHeader("User-Agent"), req.getMethod(), req.getRequestURI());
    }
}
