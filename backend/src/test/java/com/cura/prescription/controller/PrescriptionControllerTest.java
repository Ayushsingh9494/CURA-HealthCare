package com.cura.prescription.controller;

import com.cura.auth.security.JwtTokenProvider;
import com.cura.auth.security.UserPrincipal;
import com.cura.common.config.SecurityConfig;
import com.cura.common.exception.AccessDeniedException;
import com.cura.common.exception.ConflictException;
import com.cura.common.exception.CuraException;
import com.cura.prescription.dto.ItemRequest;
import com.cura.prescription.dto.PrescriptionImage;
import com.cura.prescription.dto.PrescriptionItemResponse;
import com.cura.prescription.dto.PrescriptionResponse;
import com.cura.prescription.dto.VerifyRequest;
import com.cura.prescription.entity.ItemSource;
import com.cura.prescription.entity.OcrStatus;
import com.cura.prescription.entity.VerificationStatus;
import com.cura.prescription.service.PrescriptionOcrService;
import com.cura.prescription.service.PrescriptionService;
import com.cura.user.entity.Role;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

import static org.hamcrest.Matchers.containsString;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WebMvcTest(PrescriptionController.class)
@Import(SecurityConfig.class)
@ActiveProfiles("test")
class PrescriptionControllerTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;

    @MockBean private PrescriptionService prescriptionService;
    @MockBean private PrescriptionOcrService ocrService;
    @MockBean private JwtTokenProvider jwtTokenProvider;

    private static final Instant T = Instant.parse("2026-12-01T06:00:00Z");
    private static final byte[] PNG = {(byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A, 0, 0};

    private static PrescriptionResponse rx(OcrStatus ocr, VerificationStatus v, boolean hidden) {
        List<PrescriptionItemResponse> items = hidden ? List.of() : List.of(new PrescriptionItemResponse(
                1L, "Azithral 5OO", "Azithromycin", "500 mg", "Once daily", "3 days", null, ItemSource.OCR,
                new BigDecimal("58.00"), true, "medicine=Azithral 5OO", false, false, null, null));
        return new PrescriptionResponse(7L, 1L, "Follow-up", 10L, "Asha Test", 20L, "Dr. Arjun Mehta", "Arjun Mehta",
                true, "rx.png", "image/png", null, ocr, "mock", new BigDecimal("58.00"), hidden ? null : "raw", null, T,
                v, null, null, null, hidden, items, 1, 1, T, T);
    }

    private static RequestPostProcessor as(Long id, Role role) {
        UserPrincipal principal = new UserPrincipal(id, role.name().toLowerCase() + "@cura.local", "", role, true);
        return authentication(new UsernamePasswordAuthenticationToken(
                principal, null, List.of(new SimpleGrantedAuthority("ROLE_" + role.name()))));
    }

    @Test
    void create_asDoctorWithImage_returns201() throws Exception {
        when(prescriptionService.create(eq(1L), eq(20L), eq(Role.DOCTOR), eq("note"), any()))
                .thenReturn(rx(OcrStatus.NOT_REQUESTED, VerificationStatus.UNVERIFIED, false));

        mockMvc.perform(multipart("/api/v1/prescriptions")
                        .file(new MockMultipartFile("image", "rx.png", "image/png", PNG))
                        .param("recordId", "1").param("notes", "note")
                        .with(as(20L, Role.DOCTOR)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.hasImage").value(true))
                .andExpect(jsonPath("$.data.originalImagePath").doesNotExist());
    }

    @Test
    void create_withoutImage_isAllowed() throws Exception {
        when(prescriptionService.create(eq(1L), eq(20L), eq(Role.DOCTOR), isNull(), isNull()))
                .thenReturn(rx(OcrStatus.NOT_REQUESTED, VerificationStatus.UNVERIFIED, false));

        mockMvc.perform(multipart("/api/v1/prescriptions").param("recordId", "1").with(as(20L, Role.DOCTOR)))
                .andExpect(status().isCreated());
    }

    @Test
    void create_asPatient_returns403() throws Exception {
        mockMvc.perform(multipart("/api/v1/prescriptions").param("recordId", "1").with(as(10L, Role.PATIENT)))
                .andExpect(status().isForbidden());
        verifyNoInteractions(prescriptionService);
    }

    @Test
    void create_missingRecordId_returns400() throws Exception {
        mockMvc.perform(multipart("/api/v1/prescriptions").with(as(20L, Role.DOCTOR)))
                .andExpect(status().isBadRequest());
    }

    @Test
    void get_patientUnverified_hidesItems() throws Exception {
        when(prescriptionService.get(7L, 10L, Role.PATIENT))
                .thenReturn(rx(OcrStatus.COMPLETED, VerificationStatus.UNVERIFIED, true));

        mockMvc.perform(get("/api/v1/prescriptions/7").with(as(10L, Role.PATIENT)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.itemsHidden").value(true))
                .andExpect(jsonPath("$.data.items").isEmpty())
                .andExpect(jsonPath("$.data.ocrRawText").doesNotExist());
    }

    @Test
    void get_otherPatient_returns403() throws Exception {
        when(prescriptionService.get(7L, 11L, Role.PATIENT)).thenThrow(new AccessDeniedException());
        mockMvc.perform(get("/api/v1/prescriptions/7").with(as(11L, Role.PATIENT)))
                .andExpect(status().isForbidden());
    }

    @Test
    void list_byRecord_returns200() throws Exception {
        when(prescriptionService.list(1L, 20L, Role.DOCTOR))
                .thenReturn(List.of(rx(OcrStatus.COMPLETED, VerificationStatus.UNVERIFIED, false)));
        mockMvc.perform(get("/api/v1/prescriptions").param("recordId", "1").with(as(20L, Role.DOCTOR)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].items[0].confidenceFlagged").value(true));
    }

    @Test
    void image_streamsInlineWithNoStore() throws Exception {
        when(prescriptionService.image(7L, 10L, Role.PATIENT))
                .thenReturn(new PrescriptionImage(7L, new ByteArrayResource(PNG), "image/png", "rx photo.png", PNG.length));

        mockMvc.perform(get("/api/v1/prescriptions/7/image").with(as(10L, Role.PATIENT)))
                .andExpect(status().isOk())
                .andExpect(content().contentType("image/png"))
                .andExpect(content().bytes(PNG))
                .andExpect(header().string("Content-Disposition", containsString("inline")))
                .andExpect(header().string("Cache-Control", containsString("no-store")));
    }

    @Test
    void ocr_asAuthor_returns200WithFlaggedItems() throws Exception {
        when(ocrService.runOcr(7L, 20L, Role.DOCTOR)).thenReturn(rx(OcrStatus.COMPLETED, VerificationStatus.UNVERIFIED, false));

        mockMvc.perform(post("/api/v1/prescriptions/7/ocr").with(as(20L, Role.DOCTOR)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.ocrStatus").value("COMPLETED"))
                .andExpect(jsonPath("$.data.verificationStatus").value("UNVERIFIED"))
                .andExpect(jsonPath("$.data.pendingReviewCount").value(1));
    }

    @Test
    void ocr_providerFailure_isReportedInBody() throws Exception {
        PrescriptionResponse failed = new PrescriptionResponse(7L, 1L, "Follow-up", 10L, "Asha Test", 20L, "Dr. A", "A",
                true, "rx.png", "image/png", null, OcrStatus.FAILED, "gemini:x", null, null,
                "Gemini OCR service is unreachable", T, VerificationStatus.UNVERIFIED, null, null, null, false,
                List.of(), 0, 0, T, T);
        when(ocrService.runOcr(7L, 20L, Role.DOCTOR)).thenReturn(failed);

        mockMvc.perform(post("/api/v1/prescriptions/7/ocr").with(as(20L, Role.DOCTOR)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.ocrStatus").value("FAILED"))
                .andExpect(jsonPath("$.data.ocrError").value("Gemini OCR service is unreachable"));
    }

    @Test
    void ocr_alreadyRunning_returns409() throws Exception {
        when(ocrService.runOcr(7L, 20L, Role.DOCTOR)).thenThrow(new ConflictException("running"));
        mockMvc.perform(post("/api/v1/prescriptions/7/ocr").with(as(20L, Role.DOCTOR)))
                .andExpect(status().isConflict());
    }

    @Test
    void ocr_asPatient_returns403() throws Exception {
        mockMvc.perform(post("/api/v1/prescriptions/7/ocr").with(as(10L, Role.PATIENT)))
                .andExpect(status().isForbidden());
        verifyNoInteractions(ocrService);
    }

    @Test
    void updateItem_returns200() throws Exception {
        when(prescriptionService.updateItem(eq(7L), eq(1L), eq(20L), eq(Role.DOCTOR), any()))
                .thenReturn(rx(OcrStatus.COMPLETED, VerificationStatus.UNVERIFIED, false));

        mockMvc.perform(put("/api/v1/prescriptions/7/items/1").with(as(20L, Role.DOCTOR))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new ItemRequest("Azithral 500", "500 mg", "Once daily", "3 days", null, false))))
                .andExpect(status().isOk());
    }

    @Test
    void addItem_blankName_returns400() throws Exception {
        mockMvc.perform(post("/api/v1/prescriptions/7/items").with(as(20L, Role.DOCTOR))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"medicineName\":\" \"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors.medicineName").exists());
    }

    @Test
    void verify_withUnreviewedFlaggedItems_returns422() throws Exception {
        when(prescriptionService.verify(eq(7L), eq(20L), eq(Role.DOCTOR), any()))
                .thenThrow(new CuraException("Review 1 low-confidence item before verifying"));

        mockMvc.perform(put("/api/v1/prescriptions/7/verify").with(as(20L, Role.DOCTOR))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new VerifyRequest(VerificationStatus.VERIFIED, null))))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.message").value("Review 1 low-confidence item before verifying"));
    }

    @Test
    void verify_missingStatus_returns400() throws Exception {
        mockMvc.perform(put("/api/v1/prescriptions/7/verify").with(as(20L, Role.DOCTOR))
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void verify_asPatient_returns403() throws Exception {
        mockMvc.perform(put("/api/v1/prescriptions/7/verify").with(as(10L, Role.PATIENT))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new VerifyRequest(VerificationStatus.VERIFIED, null))))
                .andExpect(status().isForbidden());
    }
}
