package com.cura.audit;

import com.cura.audit.aspect.AuditAspect;
import com.cura.audit.entity.AuditLog;
import com.cura.audit.entity.AuditOutcome;
import com.cura.audit.repository.AuditLogRepository;
import com.cura.audit.service.AuditService;
import com.cura.auth.security.UserPrincipal;
import com.cura.common.exception.AccessDeniedException;
import com.cura.common.exception.ResourceNotFoundException;
import com.cura.user.entity.Role;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.aop.aspectj.annotation.AspectJProxyFactory;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/** Exercises the real aspect + real AuditService against a mocked repository. */
class AuditAspectTest {

    /** A tiny stand-in for an audited service. */
    public static class FakeRecordService {
        @Audited(action = "RECORD_READ", resourceType = "MEDICAL_RECORD", idArg = 0)
        public Object read(Long id) {
            if (id == 403L) {
                throw new AccessDeniedException("nope");
            }
            if (id == 404L) {
                throw new ResourceNotFoundException("Medical record", id);
            }
            return "ok";
        }

        @Audited(action = "RECORD_CREATE", resourceType = "MEDICAL_RECORD")
        public AuditableResource create() {
            return () -> 77L;
        }

        @Audited(action = "RECORD_LIST", resourceType = "MEDICAL_RECORD")
        public List<String> list() {
            return List.of();
        }
    }

    private AuditLogRepository repository;
    private FakeRecordService proxy;

    @BeforeEach
    void setUp() {
        repository = mock(AuditLogRepository.class);
        AuditService auditService = new AuditService(repository, Clock.fixed(Instant.parse("2026-12-01T00:00:00Z"), ZoneOffset.UTC));
        AspectJProxyFactory factory = new AspectJProxyFactory(new FakeRecordService());
        factory.setProxyTargetClass(true);
        factory.addAspect(new AuditAspect(auditService));
        proxy = factory.getProxy();

        UserPrincipal principal = new UserPrincipal(10L, "p@cura.local", "", Role.PATIENT, true);
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(principal, null, principal.getAuthorities()));
        MockHttpServletRequest req = new MockHttpServletRequest("GET", "/api/v1/records/5");
        req.setRemoteAddr("127.0.0.1");
        req.addHeader("User-Agent", "JUnit");
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(req));
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
        RequestContextHolder.resetRequestAttributes();
    }

    private AuditLog lastEntry() {
        ArgumentCaptor<AuditLog> c = ArgumentCaptor.forClass(AuditLog.class);
        verify(repository).save(c.capture());
        return c.getValue();
    }

    @Test
    void successfulRead_isAuditedWithUserResourceAndRequest() {
        assertEquals("ok", proxy.read(5L));

        AuditLog e = lastEntry();
        assertEquals(10L, e.getUserId());
        assertEquals("RECORD_READ", e.getAction());
        assertEquals("MEDICAL_RECORD", e.getResourceType());
        assertEquals(5L, e.getResourceId());
        assertEquals(AuditOutcome.SUCCESS, e.getOutcome());
        assertEquals("127.0.0.1", e.getIpAddress());
        assertEquals("GET", e.getRequestMethod());
        assertEquals("/api/v1/records/5", e.getRequestPath());
        assertEquals("JUnit", e.getUserAgent());
    }

    @Test
    void deniedRead_isAuditedAsDeniedAndExceptionPropagates() {
        assertThrows(AccessDeniedException.class, () -> proxy.read(403L));

        AuditLog e = lastEntry();
        assertEquals(AuditOutcome.DENIED, e.getOutcome());
        assertEquals(403L, e.getResourceId());
    }

    @Test
    void notFound_isNotAudited() {
        assertThrows(ResourceNotFoundException.class, () -> proxy.read(404L));
        verifyNoInteractions(repository);
    }

    @Test
    void resourceIdComesFromAuditableResult() {
        proxy.create();
        assertEquals(77L, lastEntry().getResourceId());
    }

    @Test
    void listWithoutId_isAuditedWithNullResourceId() {
        proxy.list();
        assertNull(lastEntry().getResourceId());
    }

    @Test
    void auditFailure_doesNotBreakTheCall() {
        when(repository.save(any())).thenThrow(new RuntimeException("db down"));
        assertEquals("ok", proxy.read(5L));
    }
}
