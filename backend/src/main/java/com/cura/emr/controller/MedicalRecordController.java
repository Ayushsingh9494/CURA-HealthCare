package com.cura.emr.controller;

import com.cura.auth.security.UserPrincipal;
import com.cura.common.dto.ApiResponse;
import com.cura.emr.dto.AttachmentDownload;
import com.cura.emr.dto.AttachmentResponse;
import com.cura.emr.dto.CreateRecordRequest;
import com.cura.emr.dto.MedicalRecordResponse;
import com.cura.emr.dto.UpdateRecordRequest;
import com.cura.emr.entity.AttachmentType;
import com.cura.emr.service.AttachmentService;
import com.cura.emr.service.MedicalRecordService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Positive;
import org.springframework.core.io.Resource;
import org.springframework.http.CacheControl;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.nio.charset.StandardCharsets;
import java.util.List;

/**
 * Electronic medical records and their file attachments.
 * Ownership and confidentiality checks are enforced in the service layer.
 */
@RestController
@RequestMapping("/api/v1/records")
@Validated
@Tag(name = "Medical records", description = "EMR records, attachments, access control (synthetic data only)")
@SecurityRequirement(name = "bearerAuth")
public class MedicalRecordController {

    private final MedicalRecordService recordService;
    private final AttachmentService attachmentService;

    public MedicalRecordController(MedicalRecordService recordService, AttachmentService attachmentService) {
        this.recordService = recordService;
        this.attachmentService = attachmentService;
    }

    @GetMapping
    @PreAuthorize("hasAnyRole('PATIENT', 'DOCTOR')")
    @Operation(summary = "List records",
            description = "Patient: own records. Doctor: records they wrote, or a patient's history with ?patientId= "
                    + "(requires a confirmed/completed appointment with that patient).")
    public ResponseEntity<ApiResponse<List<MedicalRecordResponse>>> list(
            @AuthenticationPrincipal UserPrincipal principal,
            @RequestParam(required = false) @Positive Long patientId) {
        return ResponseEntity.ok(ApiResponse.ok(
                recordService.listRecords(principal.getId(), principal.getRole(), patientId)));
    }

    @PostMapping
    @PreAuthorize("hasRole('DOCTOR')")
    @Operation(summary = "Create a record", description = "For one of the doctor's CONFIRMED or COMPLETED appointments")
    public ResponseEntity<ApiResponse<MedicalRecordResponse>> create(
            @AuthenticationPrincipal UserPrincipal principal,
            @Valid @RequestBody CreateRecordRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.ok(
                recordService.createRecord(principal.getId(), request), "Medical record created"));
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAnyRole('PATIENT', 'DOCTOR', 'ADMIN')")
    @Operation(summary = "Get a record", description = "Owner patient, authoring/treating doctor, or admin (non-confidential)")
    public ResponseEntity<ApiResponse<MedicalRecordResponse>> get(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable @Positive Long id) {
        return ResponseEntity.ok(ApiResponse.ok(
                recordService.getRecord(id, principal.getId(), principal.getRole())));
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasRole('DOCTOR')")
    @Operation(summary = "Update a record", description = "Authoring doctor only")
    public ResponseEntity<ApiResponse<MedicalRecordResponse>> update(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable @Positive Long id,
            @Valid @RequestBody UpdateRecordRequest request) {
        return ResponseEntity.ok(ApiResponse.ok(
                recordService.updateRecord(id, principal.getId(), principal.getRole(), request), "Medical record updated"));
    }

    @PostMapping(path = "/{id}/attachments", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize("hasAnyRole('PATIENT', 'DOCTOR')")
    @Operation(summary = "Upload an attachment", description = "PDF, PNG or JPEG up to 10 MB. Patient owner or authoring doctor.")
    public ResponseEntity<ApiResponse<AttachmentResponse>> upload(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable @Positive Long id,
            @RequestPart("file") MultipartFile file,
            @RequestParam(name = "attachmentType", defaultValue = "OTHER") AttachmentType attachmentType) {
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.ok(
                attachmentService.upload(id, principal.getId(), principal.getRole(), file, attachmentType),
                "File uploaded"));
    }

    @GetMapping("/{id}/attachments")
    @PreAuthorize("hasAnyRole('PATIENT', 'DOCTOR', 'ADMIN')")
    @Operation(summary = "List a record's attachments")
    public ResponseEntity<ApiResponse<List<AttachmentResponse>>> attachments(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable @Positive Long id) {
        return ResponseEntity.ok(ApiResponse.ok(
                attachmentService.list(id, principal.getId(), principal.getRole())));
    }

    @GetMapping("/attachments/{attachmentId}/download")
    @PreAuthorize("hasAnyRole('PATIENT', 'DOCTOR', 'ADMIN')")
    @Operation(summary = "Download an attachment", description = "Streams the original file with its content type")
    public ResponseEntity<Resource> download(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable @Positive Long attachmentId) {
        AttachmentDownload file = attachmentService.download(attachmentId, principal.getId(), principal.getRole());
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(file.contentType()))
                .contentLength(file.sizeBytes())
                .cacheControl(CacheControl.noStore())
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment()
                        .filename(file.originalFilename(), StandardCharsets.UTF_8).build().toString())
                .body(file.resource());
    }
}
