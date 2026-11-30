package com.cura.doctor.controller;

import com.cura.auth.security.JwtTokenProvider;
import com.cura.auth.security.UserPrincipal;
import com.cura.common.config.SecurityConfig;
import com.cura.common.exception.ResourceNotFoundException;
import com.cura.doctor.dto.DoctorResponse;
import com.cura.doctor.dto.HospitalResponse;
import com.cura.doctor.service.DoctorService;
import com.cura.user.entity.Role;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.math.BigDecimal;
import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(DoctorController.class)
@Import(SecurityConfig.class)
@ActiveProfiles("test")
class DoctorControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockBean
    private DoctorService doctorService;

    @MockBean
    private JwtTokenProvider jwtTokenProvider; // real JwtAuthenticationFilter runs; token parsing is mocked

    private static final HospitalResponse HOSPITAL = new HospitalResponse(
            1L, "CURA City General Hospital", "12 Ring Road", 28.56, 77.24, null, null, true);

    private static final DoctorResponse DOCTOR = new DoctorResponse(
            5L, 20L, "Arjun", "Mehta", "Dr. Arjun Mehta", "Cardiology", 14,
            new BigDecimal("1200.00"), "bio", "SYN-CARD-0001", true, true, HOSPITAL);

    private static RequestPostProcessor asPatient() {
        UserPrincipal principal = new UserPrincipal(10L, "patient@cura.local", "", Role.PATIENT, true);
        return authentication(new UsernamePasswordAuthenticationToken(
                principal, null, List.of(new SimpleGrantedAuthority("ROLE_PATIENT"))));
    }

    @Test
    void searchDoctors_withFilters_passesThemToServiceAndReturns200() throws Exception {
        when(doctorService.searchDoctors(eq("mehta"), eq("Cardiology"), isNull(), eq(true), isNull()))
                .thenReturn(List.of(DOCTOR));

        mockMvc.perform(get("/api/v1/doctors")
                        .param("name", "mehta")
                        .param("specialization", "Cardiology")
                        .param("video", "true")
                        .with(asPatient()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data[0].fullName").value("Dr. Arjun Mehta"))
                .andExpect(jsonPath("$.data[0].consultationFee").value(1200.00))
                .andExpect(jsonPath("$.data[0].hospital.name").value("CURA City General Hospital"))
                .andExpect(jsonPath("$.data[0].acceptsVideoConsultation").value(true));
    }

    @Test
    void searchDoctors_withoutAuthentication_returns401() throws Exception {
        mockMvc.perform(get("/api/v1/doctors"))
                .andExpect(status().isUnauthorized());
        verifyNoInteractions(doctorService);
    }

    @Test
    void searchDoctors_withInvalidHospitalId_returns400() throws Exception {
        mockMvc.perform(get("/api/v1/doctors").param("hospitalId", "-3").with(asPatient()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("VALIDATION_FAILED"));
        verify(doctorService, never()).searchDoctors(any(), any(), any(), any(), any());
    }

    @Test
    void getDoctor_existing_returns200() throws Exception {
        when(doctorService.getDoctor(5L)).thenReturn(DOCTOR);

        mockMvc.perform(get("/api/v1/doctors/5").with(asPatient()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.id").value(5))
                .andExpect(jsonPath("$.data.specialization").value("Cardiology"));
    }

    @Test
    void getDoctor_missing_returns404() throws Exception {
        when(doctorService.getDoctor(404L)).thenThrow(new ResourceNotFoundException("Doctor", 404L));

        mockMvc.perform(get("/api/v1/doctors/404").with(asPatient()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error").value("RESOURCE_NOT_FOUND"));
    }

    @Test
    void getDoctor_nonNumericId_returns400() throws Exception {
        mockMvc.perform(get("/api/v1/doctors/abc").with(asPatient()))
                .andExpect(status().isBadRequest());
    }

    @Test
    void listHospitals_returns200() throws Exception {
        when(doctorService.listHospitals()).thenReturn(List.of(HOSPITAL));

        mockMvc.perform(get("/api/v1/hospitals").with(asPatient()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].name").value("CURA City General Hospital"))
                .andExpect(jsonPath("$.data[0].emergencyCapable").value(true));
    }
}
