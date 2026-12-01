package com.cura.medication.controller;

import com.cura.auth.security.JwtTokenProvider;
import com.cura.auth.security.UserPrincipal;
import com.cura.common.config.SecurityConfig;
import com.cura.common.exception.AccessDeniedException;
import com.cura.common.exception.CuraException;
import com.cura.medication.dto.ReminderResponse;
import com.cura.medication.service.ReminderService;
import com.cura.notification.controller.NotificationController;
import com.cura.notification.dto.NotificationResponse;
import com.cura.notification.entity.NotificationType;
import com.cura.notification.service.NotificationService;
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

import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WebMvcTest({ReminderController.class, NotificationController.class})
@Import(SecurityConfig.class)
@ActiveProfiles("test")
class ReminderControllerTest {

    @Autowired private MockMvc mockMvc;

    @MockBean private ReminderService reminderService;
    @MockBean private NotificationService notificationService;
    @MockBean private JwtTokenProvider jwtTokenProvider;

    private static final Instant T = Instant.parse("2026-12-02T02:30:00Z");

    private static ReminderResponse reminder() {
        return new ReminderResponse(70L, null, null, "Vitamin D", "1 tablet", null, LocalTime.of(8, 0),
                List.of(DayOfWeek.MONDAY), "Asia/Kolkata", LocalDate.parse("2026-12-02"), null, true, T, null, T);
    }

    private static RequestPostProcessor as(Long id, Role role) {
        UserPrincipal principal = new UserPrincipal(id, role.name().toLowerCase() + "@cura.local", "", role, true);
        return authentication(new UsernamePasswordAuthenticationToken(
                principal, null, List.of(new SimpleGrantedAuthority("ROLE_" + role.name()))));
    }

    private static final String BODY = "{\"medicineName\":\"Vitamin D\",\"reminderTime\":\"08:00\",\"daysOfWeek\":[\"MONDAY\"]}";

    // ── reminders ─────────────────────────────────────────────────────────

    @Test
    void create_asPatient_returns201WithTimeAndDays() throws Exception {
        when(reminderService.create(eq(10L), any())).thenReturn(reminder());

        mockMvc.perform(post("/api/v1/reminders").with(as(10L, Role.PATIENT))
                        .contentType(MediaType.APPLICATION_JSON).content(BODY))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.reminderTime").value("08:00:00"))
                .andExpect(jsonPath("$.data.daysOfWeek[0]").value("MONDAY"))
                .andExpect(jsonPath("$.data.nextDueAt").exists());
    }

    @Test
    void create_missingTime_returns400() throws Exception {
        mockMvc.perform(post("/api/v1/reminders").with(as(10L, Role.PATIENT))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"medicineName\":\"X\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors.reminderTime").exists());
        verifyNoInteractions(reminderService);
    }

    @Test
    void create_badWeekday_returns400() throws Exception {
        mockMvc.perform(post("/api/v1/reminders").with(as(10L, Role.PATIENT))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"medicineName\":\"X\",\"reminderTime\":\"08:00\",\"daysOfWeek\":[\"FUNDAY\"]}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void create_fromUnverifiedPrescription_returns422() throws Exception {
        when(reminderService.create(eq(10L), any())).thenThrow(new CuraException("Reminders can only be created from a verified prescription"));

        mockMvc.perform(post("/api/v1/reminders").with(as(10L, Role.PATIENT))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"prescriptionItemId\":30,\"reminderTime\":\"08:00\"}"))
                .andExpect(status().isUnprocessableEntity());
    }

    @Test
    void reminders_asDoctor_return403() throws Exception {
        mockMvc.perform(get("/api/v1/reminders").with(as(20L, Role.DOCTOR))).andExpect(status().isForbidden());
        mockMvc.perform(post("/api/v1/reminders").with(as(20L, Role.DOCTOR))
                .contentType(MediaType.APPLICATION_JSON).content(BODY)).andExpect(status().isForbidden());
        verifyNoInteractions(reminderService);
    }

    @Test
    void reminders_unauthenticated_return401() throws Exception {
        mockMvc.perform(get("/api/v1/reminders")).andExpect(status().isUnauthorized());
    }

    @Test
    void list_returnsOwnReminders() throws Exception {
        when(reminderService.list(10L)).thenReturn(List.of(reminder()));
        mockMvc.perform(get("/api/v1/reminders").with(as(10L, Role.PATIENT)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].medicineName").value("Vitamin D"));
    }

    @Test
    void update_someoneElsesReminder_returns403() throws Exception {
        when(reminderService.update(eq(70L), eq(11L), any())).thenThrow(new AccessDeniedException());
        mockMvc.perform(put("/api/v1/reminders/70").with(as(11L, Role.PATIENT))
                        .contentType(MediaType.APPLICATION_JSON).content(BODY))
                .andExpect(status().isForbidden());
    }

    @Test
    void delete_deactivates() throws Exception {
        when(reminderService.deactivate(70L, 10L)).thenReturn(reminder());
        mockMvc.perform(delete("/api/v1/reminders/70").with(as(10L, Role.PATIENT)))
                .andExpect(status().isOk());
        verify(reminderService).deactivate(70L, 10L);
    }

    // ── notifications ─────────────────────────────────────────────────────

    @Test
    void notifications_anyRoleSeesOwn() throws Exception {
        when(notificationService.list(20L)).thenReturn(List.of(new NotificationResponse(
                1L, NotificationType.MEDICATION_REMINDER, "Time to take X", "body", "/reminders", T, null)));
        mockMvc.perform(get("/api/v1/notifications").with(as(20L, Role.DOCTOR)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].type").value("MEDICATION_REMINDER"));
    }

    @Test
    void unreadCount_returnsNumber() throws Exception {
        when(notificationService.unreadCount(10L)).thenReturn(2L);
        mockMvc.perform(get("/api/v1/notifications/unread-count").with(as(10L, Role.PATIENT)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.count").value(2));
    }

    @Test
    void markRead_othersNotification_returns403() throws Exception {
        when(notificationService.markRead(1L, 11L)).thenThrow(new AccessDeniedException());
        mockMvc.perform(put("/api/v1/notifications/1/read").with(as(11L, Role.PATIENT)))
                .andExpect(status().isForbidden());
    }

    @Test
    void markAllRead_returnsUpdatedCount() throws Exception {
        when(notificationService.markAllRead(10L)).thenReturn(3);
        mockMvc.perform(put("/api/v1/notifications/read-all").with(as(10L, Role.PATIENT)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.updated").value(3));
    }

    @Test
    void notifications_unauthenticated_return401() throws Exception {
        mockMvc.perform(get("/api/v1/notifications")).andExpect(status().isUnauthorized());
    }
}
