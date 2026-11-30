package com.cura.prescription.controller;

import com.cura.auth.security.UserPrincipal;
import com.cura.common.dto.ApiResponse;
import com.cura.prescription.dto.ItemRequest;
import com.cura.prescription.dto.PrescriptionImage;
import com.cura.prescription.dto.PrescriptionResponse;
import com.cura.prescription.dto.VerifyRequest;
import com.cura.prescription.service.PrescriptionOcrService;
import com.cura.prescription.service.PrescriptionService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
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
 * Prescriptions: original image upload, OCR extraction, doctor corrections and verification.
 * OCR output is never final until the record's doctor verifies it.
 */
@RestController
@RequestMapping("/api/v1/prescriptions")
@Validated
@Tag(name = "Prescriptions", description = "Prescription images, OCR extraction and doctor verification (synthetic data only)")
@SecurityRequirement(name = "bearerAuth")
public class PrescriptionController {

    private final PrescriptionService prescriptionService;
    private final PrescriptionOcrService ocrService;

    public PrescriptionController(PrescriptionService prescriptionService, PrescriptionOcrService ocrService) {
        this.prescriptionService = prescriptionService;
        this.ocrService = ocrService;
    }

    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize("hasRole('DOCTOR')")
    @Operation(summary = "Create a prescription",
            description = "On a record the doctor wrote. Optional `image` (PDF/PNG/JPEG ≤ 10 MB) is stored once and never replaced.")
    public ResponseEntity<ApiResponse<PrescriptionResponse>> create(
            @AuthenticationPrincipal UserPrincipal principal,
            @RequestParam @Positive Long recordId,
            @RequestParam(required = false) @Size(max = 2000) String notes,
            @RequestPart(name = "image", required = false) MultipartFile image) {
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.ok(
                prescriptionService.create(recordId, principal.getId(), principal.getRole(), notes, image),
                "Prescription created"));
    }

    @GetMapping
    @PreAuthorize("hasAnyRole('PATIENT', 'DOCTOR', 'ADMIN')")
    @Operation(summary = "List prescriptions",
            description = "With ?recordId= for that record; without it, a patient's own or a doctor's prescriptions")
    public ResponseEntity<ApiResponse<List<PrescriptionResponse>>> list(
            @AuthenticationPrincipal UserPrincipal principal,
            @RequestParam(required = false) @Positive Long recordId) {
        return ResponseEntity.ok(ApiResponse.ok(
                prescriptionService.list(recordId, principal.getId(), principal.getRole())));
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAnyRole('PATIENT', 'DOCTOR', 'ADMIN')")
    @Operation(summary = "Get a prescription", description = "Patients see medicine lines only once VERIFIED")
    public ResponseEntity<ApiResponse<PrescriptionResponse>> get(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable @Positive Long id) {
        return ResponseEntity.ok(ApiResponse.ok(
                prescriptionService.get(id, principal.getId(), principal.getRole())));
    }

    @GetMapping("/{id}/image")
    @PreAuthorize("hasAnyRole('PATIENT', 'DOCTOR', 'ADMIN')")
    @Operation(summary = "Download the original prescription image")
    public ResponseEntity<Resource> image(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable @Positive Long id) {
        PrescriptionImage img = prescriptionService.image(id, principal.getId(), principal.getRole());
        var builder = ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(img.contentType()))
                .cacheControl(CacheControl.noStore())
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.inline()
                        .filename(img.originalFilename(), StandardCharsets.UTF_8).build().toString());
        if (img.sizeBytes() >= 0) {
            builder.contentLength(img.sizeBytes());
        }
        return builder.body(img.resource());
    }

    @PostMapping("/{id}/ocr")
    @PreAuthorize("hasRole('DOCTOR')")
    @Operation(summary = "Run OCR on the image",
            description = "Proposes unverified lines; low-confidence lines are flagged. Provider failure returns 200 with ocrStatus=FAILED.")
    public ResponseEntity<ApiResponse<PrescriptionResponse>> ocr(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable @Positive Long id) {
        return ResponseEntity.ok(ApiResponse.ok(
                ocrService.runOcr(id, principal.getId(), principal.getRole()), "OCR finished"));
    }

    @PostMapping("/{id}/items")
    @PreAuthorize("hasRole('DOCTOR')")
    @Operation(summary = "Add a line manually")
    public ResponseEntity<ApiResponse<PrescriptionResponse>> addItem(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable @Positive Long id,
            @Valid @RequestBody ItemRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.ok(
                prescriptionService.addItem(id, principal.getId(), principal.getRole(), request), "Item added"));
    }

    @PutMapping("/{id}/items/{itemId}")
    @PreAuthorize("hasRole('DOCTOR')")
    @Operation(summary = "Correct, confirm or exclude a line",
            description = "Marks the line reviewed; the original OCR snapshot is kept")
    public ResponseEntity<ApiResponse<PrescriptionResponse>> updateItem(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable @Positive Long id,
            @PathVariable @Positive Long itemId,
            @Valid @RequestBody ItemRequest request) {
        return ResponseEntity.ok(ApiResponse.ok(
                prescriptionService.updateItem(id, itemId, principal.getId(), principal.getRole(), request),
                "Item reviewed"));
    }

    @PutMapping("/{id}/verify")
    @PreAuthorize("hasRole('DOCTOR')")
    @Operation(summary = "Verify or flag",
            description = "VERIFIED locks the prescription (all low-confidence lines must be reviewed first); FLAGGED needs notes")
    public ResponseEntity<ApiResponse<PrescriptionResponse>> verify(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable @Positive Long id,
            @Valid @RequestBody VerifyRequest request) {
        return ResponseEntity.ok(ApiResponse.ok(
                prescriptionService.verify(id, principal.getId(), principal.getRole(), request),
                "Prescription " + request.status().name().toLowerCase()));
    }
}
