package com.cura.medication.controller;

import com.cura.auth.security.UserPrincipal;
import com.cura.common.dto.ApiResponse;
import com.cura.medication.dto.ReminderRequest;
import com.cura.medication.dto.ReminderResponse;
import com.cura.medication.service.ReminderService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Positive;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/** A patient's medication reminders. */
@RestController
@RequestMapping("/api/v1/reminders")
@Validated
@PreAuthorize("hasRole('PATIENT')")
@Tag(name = "Medication reminders", description = "Reminders delivered every minute by the scheduler (synthetic data only)")
@SecurityRequirement(name = "bearerAuth")
public class ReminderController {

    private final ReminderService reminderService;

    public ReminderController(ReminderService reminderService) {
        this.reminderService = reminderService;
    }

    @GetMapping
    @Operation(summary = "List my reminders", description = "Active first, with the next due time")
    public ResponseEntity<ApiResponse<List<ReminderResponse>>> list(@AuthenticationPrincipal UserPrincipal principal) {
        return ResponseEntity.ok(ApiResponse.ok(reminderService.list(principal.getId())));
    }

    @PostMapping
    @Operation(summary = "Create a reminder",
            description = "Standalone (medicineName) or from a line on my VERIFIED prescription (prescriptionItemId)")
    public ResponseEntity<ApiResponse<ReminderResponse>> create(
            @AuthenticationPrincipal UserPrincipal principal,
            @Valid @RequestBody ReminderRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.ok(
                reminderService.create(principal.getId(), request), "Reminder created"));
    }

    @PutMapping("/{id}")
    @Operation(summary = "Update a reminder", description = "Schedule, text and active flag; a prescription link cannot change")
    public ResponseEntity<ApiResponse<ReminderResponse>> update(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable @Positive Long id,
            @Valid @RequestBody ReminderRequest request) {
        return ResponseEntity.ok(ApiResponse.ok(
                reminderService.update(id, principal.getId(), request), "Reminder updated"));
    }

    @DeleteMapping("/{id}")
    @Operation(summary = "Deactivate a reminder", description = "Kept for history; it no longer fires")
    public ResponseEntity<ApiResponse<ReminderResponse>> deactivate(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable @Positive Long id) {
        return ResponseEntity.ok(ApiResponse.ok(
                reminderService.deactivate(id, principal.getId()), "Reminder deactivated"));
    }
}
