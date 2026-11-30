package com.cura.appointment.controller;

import com.cura.appointment.dto.SlotResponse;
import com.cura.appointment.service.AppointmentService;
import com.cura.common.dto.ApiResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.constraints.Positive;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * Availability slots for a doctor.
 */
@RestController
@Validated
@Tag(name = "Appointments")
@SecurityRequirement(name = "bearerAuth")
public class SlotController {

    private final AppointmentService appointmentService;

    public SlotController(AppointmentService appointmentService) {
        this.appointmentService = appointmentService;
    }

    @GetMapping("/api/v1/doctors/{id}/slots")
    @PreAuthorize("isAuthenticated()")
    @Operation(summary = "List a doctor's open slots", description = "Unbooked slots that have not started yet, earliest first")
    public ResponseEntity<ApiResponse<List<SlotResponse>>> availableSlots(@PathVariable @Positive Long id) {
        return ResponseEntity.ok(ApiResponse.ok(appointmentService.getAvailableSlots(id)));
    }
}
