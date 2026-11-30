package com.cura.appointment.controller;

import com.cura.appointment.dto.AppointmentResponse;
import com.cura.appointment.dto.BookAppointmentRequest;
import com.cura.appointment.service.AppointmentService;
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
 * Appointment booking, listing and cancellation.
 */
@RestController
@RequestMapping("/api/v1/appointments")
@Validated
@Tag(name = "Appointments", description = "Conflict-safe appointment booking and cancellation")
@SecurityRequirement(name = "bearerAuth")
public class AppointmentController {

    private final AppointmentService appointmentService;

    public AppointmentController(AppointmentService appointmentService) {
        this.appointmentService = appointmentService;
    }

    @PostMapping
    @PreAuthorize("hasRole('PATIENT')")
    @Operation(summary = "Book an appointment",
            description = "Atomically reserves the slot. Returns 409 if the slot is already booked.")
    public ResponseEntity<ApiResponse<AppointmentResponse>> book(
            @AuthenticationPrincipal UserPrincipal principal,
            @Valid @RequestBody BookAppointmentRequest request) {
        AppointmentResponse created = appointmentService.bookAppointment(principal.getId(), request);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.ok(created, "Appointment booked successfully"));
    }

    @GetMapping
    @PreAuthorize("hasAnyRole('PATIENT', 'DOCTOR')")
    @Operation(summary = "List my appointments",
            description = "Patients see their bookings; doctors see their schedule")
    public ResponseEntity<ApiResponse<List<AppointmentResponse>>> list(
            @AuthenticationPrincipal UserPrincipal principal) {
        return ResponseEntity.ok(ApiResponse.ok(
                appointmentService.getMyAppointments(principal.getId(), principal.getRole())));
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAnyRole('PATIENT', 'DOCTOR')")
    @Operation(summary = "Get one appointment", description = "Only the patient or doctor in the appointment may view it")
    public ResponseEntity<ApiResponse<AppointmentResponse>> get(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable @Positive Long id) {
        return ResponseEntity.ok(ApiResponse.ok(appointmentService.getAppointmentById(id, principal.getId())));
    }

    @PutMapping("/{id}/cancel")
    @PreAuthorize("hasAnyRole('PATIENT', 'DOCTOR')")
    @Operation(summary = "Cancel an appointment", description = "Marks it CANCELLED and frees the slot")
    public ResponseEntity<ApiResponse<AppointmentResponse>> cancel(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable @Positive Long id) {
        return ResponseEntity.ok(ApiResponse.ok(
                appointmentService.cancelAppointment(id, principal.getId()), "Appointment cancelled"));
    }
}
