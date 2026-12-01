package com.cura.triage;

import com.cura.auth.security.JwtTokenProvider;
import com.cura.auth.security.UserPrincipal;
import com.cura.common.config.SecurityConfig;
import com.cura.common.exception.ConflictException;
import com.cura.triage.controller.TriageController;
import com.cura.triage.dto.TriageDtos;
import com.cura.triage.dto.TriageDtos.ComplaintResponse;
import com.cura.triage.dto.TriageDtos.QuestionView;
import com.cura.triage.dto.TriageDtos.ResultView;
import com.cura.triage.dto.TriageDtos.SessionResponse;
import com.cura.triage.service.TriageService;
import com.cura.user.entity.Role;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.time.Instant;
import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WebMvcTest(TriageController.class)
@Import(SecurityConfig.class)
@ActiveProfiles("test")
class TriageControllerTest {

    @Autowired private MockMvc mockMvc;
    @MockBean private TriageService triageService;
    @MockBean private JwtTokenProvider jwtTokenProvider;

    private static final Instant T = Instant.parse("2026-12-01T10:00:00Z");

    private static RequestPostProcessor as(Long id, Role role) {
        UserPrincipal principal = new UserPrincipal(id, role.name().toLowerCase() + "@cura.local", "", role, true);
        return authentication(new UsernamePasswordAuthenticationToken(
                principal, null, List.of(new SimpleGrantedAuthority("ROLE_" + role.name()))));
    }

    private static SessionResponse inProgress() {
        return new SessionResponse(1L, "IN_PROGRESS", "E_201", "Do you have a cough?", 0,
                new QuestionView("E_159", "Did you lose consciousness?", 1, true), null, T, null);
    }

    private static SessionResponse done() {
        return new SessionResponse(1L, "COMPLETED", "E_201", "Do you have a cough?", 14, null,
                new ResultView("URGENT", "See a doctor today", "advice", "General Medicine", null,
                        TriageDtos.DISCLAIMER, "triage-lr-2.0"), T, T);
    }

    @Test
    void complaints_asPatient() throws Exception {
        when(triageService.complaints()).thenReturn(List.of(new ComplaintResponse("E_201", "Do you have a cough?")));
        mockMvc.perform(get("/api/v1/triage/complaints").with(as(10L, Role.PATIENT)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].code").value("E_201"));
    }

    @Test
    void start_returns201WithFirstQuestion() throws Exception {
        when(triageService.start(eq(10L), any())).thenReturn(inProgress());
        mockMvc.perform(post("/api/v1/triage/sessions").with(as(10L, Role.PATIENT))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"age\":35,\"sex\":\"F\",\"complaintCode\":\"E_201\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.question.code").value("E_159"))
                .andExpect(jsonPath("$.data.question.screening").value(true));
    }

    @Test
    void start_invalidInput_returns400() throws Exception {
        mockMvc.perform(post("/api/v1/triage/sessions").with(as(10L, Role.PATIENT))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"age\":200,\"sex\":\"X\",\"complaintCode\":\"\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors.age").exists())
                .andExpect(jsonPath("$.fieldErrors.sex").exists())
                .andExpect(jsonPath("$.fieldErrors.complaintCode").exists());
        verifyNoInteractions(triageService);
    }

    @Test
    void answer_returnsResultWithDisclaimer() throws Exception {
        when(triageService.answer(eq(1L), eq(10L), any())).thenReturn(done());
        mockMvc.perform(post("/api/v1/triage/sessions/1/answers").with(as(10L, Role.PATIENT))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"questionCode\":\"E_91\",\"answer\":false}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.result.urgency").value("URGENT"))
                .andExpect(jsonPath("$.data.result.disclaimer")
                        .value("This is AI-assisted guidance and NOT a validated medical diagnosis."));
    }

    @Test
    void answer_missingAnswer_returns400() throws Exception {
        mockMvc.perform(post("/api/v1/triage/sessions/1/answers").with(as(10L, Role.PATIENT))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"questionCode\":\"E_91\"}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void answer_staleQuestion_returns409() throws Exception {
        when(triageService.answer(eq(1L), eq(10L), any())).thenThrow(new ConflictException("stale"));
        mockMvc.perform(post("/api/v1/triage/sessions/1/answers").with(as(10L, Role.PATIENT))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"questionCode\":\"E_91\",\"answer\":true}"))
                .andExpect(status().isConflict());
    }

    @Test
    void triage_asDoctor_returns403() throws Exception {
        mockMvc.perform(get("/api/v1/triage/complaints").with(as(20L, Role.DOCTOR))).andExpect(status().isForbidden());
        verifyNoInteractions(triageService);
    }

    @Test
    void triage_unauthenticated_returns401() throws Exception {
        mockMvc.perform(get("/api/v1/triage/sessions")).andExpect(status().isUnauthorized());
    }
}
