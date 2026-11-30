package com.cura.appointment.controller;

import com.cura.appointment.dto.AppointmentResponse;
import com.cura.appointment.dto.CreateSlotsRequest;
import com.cura.appointment.dto.SlotResponse;
import com.cura.appointment.dto.UpdateAppointmentStatusRequest;
import com.cura.appointment.entity.AppointmentStatus;
import com.cura.appointment.entity.SlotType;
import com.cura.appointment.service.DoctorScheduleService;
import com.cura.auth.security.JwtTokenProvider;
import com.cura.auth.security.UserPrincipal;
import com.cura.common.config.SecurityConfig;
import com.cura.common.exception.AccessDeniedException;
import com.cura.common.exception.ConflictException;
import com.cura.common.exception.CuraException;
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

@WebMvcTest(DoctorScheduleController.class)
@Import(SecurityConfig.class)
@ActiveProfiles("test")
class DoctorScheduleControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @MockBean
    private DoctorScheduleService scheduleService;

    @MockBean
    private JwtTokenProvider jwtTokenProvider;

    private static final Instant START = Instant.parse("2026-12-05T04:30:00Z");

    private static AppointmentResponse appointment(AppointmentStatus status) {
        return new AppointmentResponse(500L, 10L, "Priya Sharma", 5L, "Dr. Arjun Mehta", "Cardiology",
                null, 100L, START, START.plusSeconds(1800), SlotType.IN_PERSON,
                status, null, null, "Bring reports", null, START, START);
    }

    private static RequestPostProcessor as(Long id, Role role) {
        UserPrincipal principal = new UserPrincipal(id, role.name().toLowerCase() + "@cura.local", "", role, true);
        return authentication(new UsernamePasswordAuthenticationToken(
                principal, null, List.of(new SimpleGrantedAuthority("ROLE_" + role.name()))));
    }

    private String json(Object o) throws Exception {
        return objectMapper.writeValueAsString(o);
    }

    // ── PUT /appointments/{id}/status ─────────────────────────────────────

    @Test
    void updateStatus_asDoctor_returns200() throws Exception {
        when(scheduleService.updateStatus(eq(500L), eq(20L), any())).thenReturn(appointment(AppointmentStatus.CONFIRMED));

        mockMvc.perform(put("/api/v1/appointments/500/status").with(as(20L, Role.DOCTOR))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(new UpdateAppointmentStatusRequest(AppointmentStatus.CONFIRMED, "Bring reports"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("CONFIRMED"))
                .andExpect(jsonPath("$.data.doctorNotes").value("Bring reports"));
    }

    @Test
    void updateStatus_asPatient_returns403() throws Exception {
        mockMvc.perform(put("/api/v1/appointments/500/status").with(as(10L, Role.PATIENT))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(new UpdateAppointmentStatusRequest(AppointmentStatus.CONFIRMED, null))))
                .andExpect(status().isForbidden());
        verifyNoInteractions(scheduleService);
    }

    @Test
    void updateStatus_invalidTransition_returns422() throws Exception {
        when(scheduleService.updateStatus(eq(500L), eq(20L), any()))
                .thenThrow(new CuraException("Appointment is already COMPLETED"));

        mockMvc.perform(put("/api/v1/appointments/500/status").with(as(20L, Role.DOCTOR))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(new UpdateAppointmentStatusRequest(AppointmentStatus.COMPLETED, null))))
                .andExpect(status().isUnprocessableEntity());
    }

    @Test
    void updateStatus_missingStatus_returns400() throws Exception {
        mockMvc.perform(put("/api/v1/appointments/500/status").with(as(20L, Role.DOCTOR))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void updateStatus_unknownStatusValue_returns400() throws Exception {
        mockMvc.perform(put("/api/v1/appointments/500/status").with(as(20L, Role.DOCTOR))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"DONE\"}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void updateStatus_otherDoctorsAppointment_returns403() throws Exception {
        when(scheduleService.updateStatus(eq(500L), eq(21L), any())).thenThrow(new AccessDeniedException());

        mockMvc.perform(put("/api/v1/appointments/500/status").with(as(21L, Role.DOCTOR))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(new UpdateAppointmentStatusRequest(AppointmentStatus.CONFIRMED, null))))
                .andExpect(status().isForbidden());
    }

    // ── /doctors/me/slots ─────────────────────────────────────────────────

    @Test
    void mySlots_asDoctor_returnsSlots() throws Exception {
        when(scheduleService.getMySlots(20L)).thenReturn(List.of(
                new SlotResponse(1L, 5L, START, START.plusSeconds(1800), SlotType.IN_PERSON, true)));

        mockMvc.perform(get("/api/v1/doctors/me/slots").with(as(20L, Role.DOCTOR)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].booked").value(true));
    }

    @Test
    void mySlots_unauthenticated_returns401() throws Exception {
        mockMvc.perform(get("/api/v1/doctors/me/slots"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void createSlots_asDoctor_returns201() throws Exception {
        when(scheduleService.createSlots(eq(20L), any(CreateSlotsRequest.class))).thenReturn(List.of(
                new SlotResponse(1L, 5L, START, START.plusSeconds(1800), SlotType.IN_PERSON, false)));

        mockMvc.perform(post("/api/v1/doctors/me/slots").with(as(20L, Role.DOCTOR))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(new CreateSlotsRequest(START, 30, 1, SlotType.IN_PERSON))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data[0].id").value(1));
    }

    @Test
    void createSlots_invalidBody_returns400() throws Exception {
        mockMvc.perform(post("/api/v1/doctors/me/slots").with(as(20L, Role.DOCTOR))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(new CreateSlotsRequest(START, 5, 50, SlotType.IN_PERSON))))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(scheduleService);
    }

    @Test
    void createSlots_overlap_returns409() throws Exception {
        when(scheduleService.createSlots(eq(20L), any(CreateSlotsRequest.class)))
                .thenThrow(new ConflictException("overlap"));

        mockMvc.perform(post("/api/v1/doctors/me/slots").with(as(20L, Role.DOCTOR))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(new CreateSlotsRequest(START, 30, 1, SlotType.IN_PERSON))))
                .andExpect(status().isConflict());
    }

    @Test
    void createSlots_asPatient_returns403() throws Exception {
        mockMvc.perform(post("/api/v1/doctors/me/slots").with(as(10L, Role.PATIENT))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(new CreateSlotsRequest(START, 30, 1, SlotType.IN_PERSON))))
                .andExpect(status().isForbidden());
    }

    @Test
    void deleteSlot_asDoctor_returns200() throws Exception {
        mockMvc.perform(delete("/api/v1/doctors/me/slots/7").with(as(20L, Role.DOCTOR)))
                .andExpect(status().isOk());
        verify(scheduleService).deleteSlot(20L, 7L);
    }

    @Test
    void deleteSlot_booked_returns409() throws Exception {
        doThrow(new ConflictException("booked")).when(scheduleService).deleteSlot(20L, 7L);

        mockMvc.perform(delete("/api/v1/doctors/me/slots/7").with(as(20L, Role.DOCTOR)))
                .andExpect(status().isConflict());
    }
}
