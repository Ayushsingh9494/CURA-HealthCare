package com.cura.emr.controller;

import com.cura.auth.security.JwtTokenProvider;
import com.cura.auth.security.UserPrincipal;
import com.cura.common.config.SecurityConfig;
import com.cura.common.exception.AccessDeniedException;
import com.cura.common.exception.CuraException;
import com.cura.common.exception.ResourceNotFoundException;
import com.cura.emr.dto.AttachmentDownload;
import com.cura.emr.dto.AttachmentResponse;
import com.cura.emr.dto.CreateRecordRequest;
import com.cura.emr.dto.MedicalRecordResponse;
import com.cura.emr.entity.AttachmentType;
import com.cura.emr.service.AttachmentService;
import com.cura.emr.service.MedicalRecordService;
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

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

import static org.hamcrest.Matchers.containsString;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WebMvcTest(MedicalRecordController.class)
@Import(SecurityConfig.class)
@ActiveProfiles("test")
class MedicalRecordControllerTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;

    @MockBean private MedicalRecordService recordService;
    @MockBean private AttachmentService attachmentService;
    @MockBean private JwtTokenProvider jwtTokenProvider;

    private static final Instant T = Instant.parse("2026-12-01T05:00:00Z");
    private static final byte[] PDF = "%PDF-1.4 synthetic".getBytes();

    private static MedicalRecordResponse record() {
        return new MedicalRecordResponse(1L, 10L, "Asha Test", 5L, 20L, "Dr. Arjun Mehta", "Cardiology", 300L, T,
                "Follow-up", "Hypertension (synthetic)", null, LocalDate.parse("2026-12-20"), false, 0, T, T);
    }

    private static AttachmentResponse attachment() {
        return new AttachmentResponse(50L, 1L, "report.pdf", "application/pdf", PDF.length,
                AttachmentType.LAB_REPORT, 10L, "Asha Test", T);
    }

    private static RequestPostProcessor as(Long id, Role role) {
        UserPrincipal principal = new UserPrincipal(id, role.name().toLowerCase() + "@cura.local", "", role, true);
        return authentication(new UsernamePasswordAuthenticationToken(
                principal, null, List.of(new SimpleGrantedAuthority("ROLE_" + role.name()))));
    }

    // ── records ───────────────────────────────────────────────────────────

    @Test
    void list_asPatient_returnsRecords() throws Exception {
        when(recordService.listRecords(10L, Role.PATIENT, null)).thenReturn(List.of(record()));

        mockMvc.perform(get("/api/v1/records").with(as(10L, Role.PATIENT)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].title").value("Follow-up"));
    }

    @Test
    void list_doctorWithPatientIdButNoCareRelationship_returns403() throws Exception {
        when(recordService.listRecords(20L, Role.DOCTOR, 10L)).thenThrow(new AccessDeniedException());

        mockMvc.perform(get("/api/v1/records").param("patientId", "10").with(as(20L, Role.DOCTOR)))
                .andExpect(status().isForbidden());
    }

    @Test
    void list_asAdmin_returns403() throws Exception {
        mockMvc.perform(get("/api/v1/records").with(as(1L, Role.ADMIN)))
                .andExpect(status().isForbidden());
        verifyNoInteractions(recordService);
    }

    @Test
    void list_unauthenticated_returns401() throws Exception {
        mockMvc.perform(get("/api/v1/records")).andExpect(status().isUnauthorized());
    }

    @Test
    void create_asDoctor_returns201() throws Exception {
        when(recordService.createRecord(eq(20L), any(CreateRecordRequest.class))).thenReturn(record());

        mockMvc.perform(post("/api/v1/records").with(as(20L, Role.DOCTOR))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new CreateRecordRequest(300L, "Follow-up", null, null, null, false))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.id").value(1));
    }

    @Test
    void create_asPatient_returns403() throws Exception {
        mockMvc.perform(post("/api/v1/records").with(as(10L, Role.PATIENT))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new CreateRecordRequest(300L, "Follow-up", null, null, null, false))))
                .andExpect(status().isForbidden());
        verifyNoInteractions(recordService);
    }

    @Test
    void create_missingTitleAndAppointment_returns400() throws Exception {
        mockMvc.perform(post("/api/v1/records").with(as(20L, Role.DOCTOR))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"  \"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors.title").exists())
                .andExpect(jsonPath("$.fieldErrors.appointmentId").exists());
    }

    @Test
    void create_forPendingAppointment_returns422() throws Exception {
        when(recordService.createRecord(eq(20L), any())).thenThrow(new CuraException("not confirmed"));

        mockMvc.perform(post("/api/v1/records").with(as(20L, Role.DOCTOR))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new CreateRecordRequest(300L, "Follow-up", null, null, null, false))))
                .andExpect(status().isUnprocessableEntity());
    }

    @Test
    void get_patientBReadingPatientARecord_returns403() throws Exception {
        when(recordService.getRecord(1L, 11L, Role.PATIENT)).thenThrow(new AccessDeniedException());

        mockMvc.perform(get("/api/v1/records/1").with(as(11L, Role.PATIENT)))
                .andExpect(status().isForbidden());
    }

    @Test
    void get_owner_returns200() throws Exception {
        when(recordService.getRecord(1L, 10L, Role.PATIENT)).thenReturn(record());

        mockMvc.perform(get("/api/v1/records/1").with(as(10L, Role.PATIENT)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.diagnosis").value("Hypertension (synthetic)"));
    }

    @Test
    void get_missing_returns404() throws Exception {
        when(recordService.getRecord(9L, 10L, Role.PATIENT)).thenThrow(new ResourceNotFoundException("Medical record", 9L));

        mockMvc.perform(get("/api/v1/records/9").with(as(10L, Role.PATIENT)))
                .andExpect(status().isNotFound());
    }

    @Test
    void update_asPatient_returns403() throws Exception {
        mockMvc.perform(put("/api/v1/records/1").with(as(10L, Role.PATIENT))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"x\",\"confidential\":false}"))
                .andExpect(status().isForbidden());
        verifyNoInteractions(recordService);
    }

    // ── attachments ───────────────────────────────────────────────────────

    @Test
    void upload_asOwnerPatient_returns201() throws Exception {
        when(attachmentService.upload(eq(1L), eq(10L), eq(Role.PATIENT), any(), eq(AttachmentType.LAB_REPORT)))
                .thenReturn(attachment());

        mockMvc.perform(multipart("/api/v1/records/1/attachments")
                        .file(new MockMultipartFile("file", "report.pdf", "application/pdf", PDF))
                        .param("attachmentType", "LAB_REPORT")
                        .with(as(10L, Role.PATIENT)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.originalFilename").value("report.pdf"))
                .andExpect(jsonPath("$.data.filePath").doesNotExist());
    }

    @Test
    void upload_withoutFile_returns400() throws Exception {
        mockMvc.perform(multipart("/api/v1/records/1/attachments").with(as(10L, Role.PATIENT)))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(attachmentService);
    }

    @Test
    void upload_withJsonBody_returns415() throws Exception {
        mockMvc.perform(post("/api/v1/records/1/attachments").with(as(10L, Role.PATIENT))
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isUnsupportedMediaType());
        verifyNoInteractions(attachmentService);
    }

    @Test
    void deleteRecord_unsupportedMethod_returns405() throws Exception {
        mockMvc.perform(delete("/api/v1/records/1").with(as(20L, Role.DOCTOR)))
                .andExpect(status().isMethodNotAllowed());
    }

    @Test
    void upload_disallowedType_returns422() throws Exception {
        when(attachmentService.upload(any(), any(), any(), any(), any()))
                .thenThrow(new CuraException("Only PDF, PNG and JPEG files are allowed"));

        mockMvc.perform(multipart("/api/v1/records/1/attachments")
                        .file(new MockMultipartFile("file", "x.exe", "application/octet-stream", new byte[]{'M', 'Z'}))
                        .with(as(10L, Role.PATIENT)))
                .andExpect(status().isUnprocessableEntity());
    }

    @Test
    void upload_asAdmin_returns403() throws Exception {
        mockMvc.perform(multipart("/api/v1/records/1/attachments")
                        .file(new MockMultipartFile("file", "report.pdf", "application/pdf", PDF))
                        .with(as(1L, Role.ADMIN)))
                .andExpect(status().isForbidden());
    }

    @Test
    void listAttachments_returns200() throws Exception {
        when(attachmentService.list(1L, 20L, Role.DOCTOR)).thenReturn(List.of(attachment()));

        mockMvc.perform(get("/api/v1/records/1/attachments").with(as(20L, Role.DOCTOR)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].attachmentType").value("LAB_REPORT"));
    }

    @Test
    void download_streamsFileWithHeaders() throws Exception {
        when(attachmentService.download(50L, 10L, Role.PATIENT)).thenReturn(new AttachmentDownload(
                50L, new ByteArrayResource(PDF), "application/pdf", "blood report.pdf", PDF.length));

        mockMvc.perform(get("/api/v1/records/attachments/50/download").with(as(10L, Role.PATIENT)))
                .andExpect(status().isOk())
                .andExpect(content().contentType("application/pdf"))
                .andExpect(content().bytes(PDF))
                .andExpect(header().string("Content-Disposition", containsString("attachment")))
                .andExpect(header().string("Content-Disposition", containsString("blood")))
                .andExpect(header().string("Cache-Control", containsString("no-store")));
    }

    @Test
    void download_unauthorisedReader_returns403() throws Exception {
        when(attachmentService.download(50L, 11L, Role.PATIENT)).thenThrow(new AccessDeniedException());

        mockMvc.perform(get("/api/v1/records/attachments/50/download").with(as(11L, Role.PATIENT)))
                .andExpect(status().isForbidden());
    }
}
