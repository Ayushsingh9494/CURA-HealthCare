package com.cura.appointment.controller;

import com.cura.appointment.dto.AppointmentResponse;
import com.cura.appointment.dto.CreateSlotsRequest;
import com.cura.appointment.dto.SlotResponse;
import com.cura.appointment.dto.UpdateAppointmentStatusRequest;
import com.cura.appointment.service.DoctorScheduleService;
import com.cura.auth.security.UserPrincipal;
import com.cura.common.dto.ApiResponse;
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

/**
 * Doctor-only schedule management: appointment status changes and own availability slots.
 */
@RestController
@Validated
@PreAuthorize("hasRole('DOCTOR')")
@Tag(name = "Doctor schedule", description = "Doctors confirm/complete appointments and manage their slots")
@SecurityRequirement(name = "bearerAuth")
public class DoctorScheduleController {

    private final DoctorScheduleService scheduleService;

    public DoctorScheduleController(DoctorScheduleService scheduleService) {
        this.scheduleService = scheduleService;
    }

    @PutMapping("/api/v1/appointments/{id}/status")
    @Operation(summary = "Update appointment status",
            description = "CONFIRMED, COMPLETED or NO_SHOW, with optional doctor notes. 422 on an invalid transition.")
    public ResponseEntity<ApiResponse<AppointmentResponse>> updateStatus(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable @Positive Long id,
            @Valid @RequestBody UpdateAppointmentStatusRequest request) {
        return ResponseEntity.ok(ApiResponse.ok(
                scheduleService.updateStatus(id, principal.getId(), request), "Appointment updated"));
    }

    @GetMapping("/api/v1/doctors/me/slots")
    @Operation(summary = "List my upcoming slots", description = "Booked and open slots that have not started yet")
    public ResponseEntity<ApiResponse<List<SlotResponse>>> mySlots(@AuthenticationPrincipal UserPrincipal principal) {
        return ResponseEntity.ok(ApiResponse.ok(scheduleService.getMySlots(principal.getId())));
    }

    @PostMapping("/api/v1/doctors/me/slots")
    @Operation(summary = "Publish slots",
            description = "Creates `count` consecutive slots. 409 if any would overlap an existing slot.")
    public ResponseEntity<ApiResponse<List<SlotResponse>>> createSlots(
            @AuthenticationPrincipal UserPrincipal principal,
            @Valid @RequestBody CreateSlotsRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.ok(
                scheduleService.createSlots(principal.getId(), request), "Slots created"));
    }

    @DeleteMapping("/api/v1/doctors/me/slots/{slotId}")
    @Operation(summary = "Remove an open slot", description = "409 if the slot is booked or has appointment history")
    public ResponseEntity<ApiResponse<Void>> deleteSlot(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable @Positive Long slotId) {
        scheduleService.deleteSlot(principal.getId(), slotId);
        return ResponseEntity.ok(ApiResponse.ok(null, "Slot removed"));
    }
}
