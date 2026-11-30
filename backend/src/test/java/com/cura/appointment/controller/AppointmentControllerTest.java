package com.cura.appointment.controller;

import com.cura.appointment.dto.AppointmentResponse;
import com.cura.appointment.dto.BookAppointmentRequest;
import com.cura.appointment.dto.SlotResponse;
import com.cura.appointment.entity.AppointmentStatus;
import com.cura.appointment.entity.SlotType;
import com.cura.appointment.service.AppointmentService;
import com.cura.auth.security.JwtTokenProvider;
import com.cura.auth.security.UserPrincipal;
import com.cura.common.config.SecurityConfig;
import com.cura.common.exception.AccessDeniedException;
import com.cura.common.exception.ConflictException;
import com.cura.common.exception.ResourceNotFoundException;
import com.cura.user.entity.Role;
import com.fasterxml.jackson.databind.ObjectMapper;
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
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest({AppointmentController.class, SlotController.class})
@Import(SecurityConfig.class)
@ActiveProfiles("test")
class AppointmentControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @MockBean
    private AppointmentService appointmentService;

    @MockBean
    private JwtTokenProvider jwtTokenProvider; // real JwtAuthenticationFilter runs; token parsing is mocked

    private static final Instant START = Instant.parse("2026-12-05T04:30:00Z");

    private static AppointmentResponse appointment(AppointmentStatus status) {
        return new AppointmentResponse(500L, 10L, "Priya Sharma", 5L, "Dr. Arjun Mehta", "Cardiology",
                "CURA City General Hospital", 100L, START, START.plusSeconds(1800), SlotType.IN_PERSON,
                status, "Follow-up", null, null, null, START, START);
    }

    private static RequestPostProcessor as(Long id, Role role) {
        UserPrincipal principal = new UserPrincipal(id, role.name().toLowerCase() + "@cura.local", "", role, true);
        return authentication(new UsernamePasswordAuthenticationToken(
                principal, null, List.of(new SimpleGrantedAuthority("ROLE_" + role.name()))));
    }

    // ── POST /appointments ────────────────────────────────────────────────

    @Test
    void book_asPatient_returns201() throws Exception {
        when(appointmentService.bookAppointment(eq(10L), any())).thenReturn(appointment(AppointmentStatus.PENDING));

        mockMvc.perform(post("/api/v1/appointments")
                        .with(as(10L, Role.PATIENT))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new BookAppointmentRequest(100L, "Follow-up", null))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.id").value(500))
                .andExpect(jsonPath("$.data.status").value("PENDING"))
                .andExpect(jsonPath("$.data.startTime").value("2026-12-05T04:30:00Z"));
    }

    @Test
    void book_slotAlreadyBooked_returns409() throws Exception {
        when(appointmentService.bookAppointment(eq(10L), any()))
                .thenThrow(new ConflictException("This slot has already been booked."));

        mockMvc.perform(post("/api/v1/appointments")
                        .with(as(10L, Role.PATIENT))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new BookAppointmentRequest(100L, null, null))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.error").value("CONFLICT"));
    }

    @Test
    void book_missingSlotId_returns400() throws Exception {
        mockMvc.perform(post("/api/v1/appointments")
                        .with(as(10L, Role.PATIENT))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"x\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.fieldErrors.slotId").exists());
        verifyNoInteractions(appointmentService);
    }

    @Test
    void book_asDoctor_returns403() throws Exception {
        mockMvc.perform(post("/api/v1/appointments")
                        .with(as(20L, Role.DOCTOR))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new BookAppointmentRequest(100L, null, null))))
                .andExpect(status().isForbidden());
        verifyNoInteractions(appointmentService);
    }

    @Test
    void book_unauthenticated_returns401() throws Exception {
        mockMvc.perform(post("/api/v1/appointments")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new BookAppointmentRequest(100L, null, null))))
                .andExpect(status().isUnauthorized());
    }

    // ── GET /appointments ─────────────────────────────────────────────────

    @Test
    void list_asPatient_returnsOwnAppointments() throws Exception {
        when(appointmentService.getMyAppointments(10L, Role.PATIENT))
                .thenReturn(List.of(appointment(AppointmentStatus.PENDING)));

        mockMvc.perform(get("/api/v1/appointments").with(as(10L, Role.PATIENT)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(1))
                .andExpect(jsonPath("$.data[0].doctorName").value("Dr. Arjun Mehta"));
    }

    @Test
    void list_asResponder_returns403() throws Exception {
        mockMvc.perform(get("/api/v1/appointments").with(as(30L, Role.RESPONDER)))
                .andExpect(status().isForbidden());
        verifyNoInteractions(appointmentService);
    }

    @Test
    void getOne_byNonParticipant_returns403() throws Exception {
        when(appointmentService.getAppointmentById(500L, 11L)).thenThrow(new AccessDeniedException());

        mockMvc.perform(get("/api/v1/appointments/500").with(as(11L, Role.PATIENT)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error").value("ACCESS_DENIED"));
    }

    // ── PUT /appointments/{id}/cancel ─────────────────────────────────────

    @Test
    void cancel_asParticipant_returns200() throws Exception {
        when(appointmentService.cancelAppointment(500L, 10L)).thenReturn(appointment(AppointmentStatus.CANCELLED));

        mockMvc.perform(put("/api/v1/appointments/500/cancel").with(as(10L, Role.PATIENT)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("CANCELLED"));
    }

    @Test
    void cancel_byNonParticipant_returns403() throws Exception {
        when(appointmentService.cancelAppointment(500L, 11L)).thenThrow(new AccessDeniedException());

        mockMvc.perform(put("/api/v1/appointments/500/cancel").with(as(11L, Role.PATIENT)))
                .andExpect(status().isForbidden());
    }

    @Test
    void cancel_missing_returns404() throws Exception {
        when(appointmentService.cancelAppointment(404L, 10L))
                .thenThrow(new ResourceNotFoundException("Appointment", 404L));

        mockMvc.perform(put("/api/v1/appointments/404/cancel").with(as(10L, Role.PATIENT)))
                .andExpect(status().isNotFound());
    }

    // ── GET /doctors/{id}/slots ───────────────────────────────────────────

    @Test
    void slots_returnsAvailableSlots() throws Exception {
        when(appointmentService.getAvailableSlots(5L)).thenReturn(List.of(
                new SlotResponse(100L, 5L, START, START.plusSeconds(1800), SlotType.VIDEO, false)));

        mockMvc.perform(get("/api/v1/doctors/5/slots").with(as(10L, Role.PATIENT)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].id").value(100))
                .andExpect(jsonPath("$.data[0].slotType").value("VIDEO"))
                .andExpect(jsonPath("$.data[0].booked").value(false));
    }

    @Test
    void slots_unknownDoctor_returns404() throws Exception {
        when(appointmentService.getAvailableSlots(404L)).thenThrow(new ResourceNotFoundException("Doctor", 404L));

        mockMvc.perform(get("/api/v1/doctors/404/slots").with(as(10L, Role.PATIENT)))
                .andExpect(status().isNotFound());
    }
}
