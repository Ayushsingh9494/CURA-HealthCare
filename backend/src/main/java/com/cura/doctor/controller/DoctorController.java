package com.cura.doctor.controller;

import com.cura.common.dto.ApiResponse;
import com.cura.doctor.dto.DoctorResponse;
import com.cura.doctor.dto.HospitalResponse;
import com.cura.doctor.service.DoctorService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * Doctor directory and hospital listing. Available to any authenticated user.
 */
@RestController
@RequestMapping("/api/v1")
@Validated
@Tag(name = "Doctors", description = "Doctor directory search and hospital listing")
@SecurityRequirement(name = "bearerAuth")
public class DoctorController {

    private final DoctorService doctorService;

    public DoctorController(DoctorService doctorService) {
        this.doctorService = doctorService;
    }

    @GetMapping("/doctors")
    @PreAuthorize("isAuthenticated()")
    @Operation(summary = "Search doctors", description = "Filter by name, specialization, hospital, video support and availability")
    public ResponseEntity<ApiResponse<List<DoctorResponse>>> searchDoctors(
            @RequestParam(required = false) @Size(max = 100) String name,
            @RequestParam(required = false) @Size(max = 100) String specialization,
            @RequestParam(required = false) @Positive Long hospitalId,
            @RequestParam(required = false) Boolean video,
            @RequestParam(required = false) Boolean available) {
        return ResponseEntity.ok(ApiResponse.ok(
                doctorService.searchDoctors(name, specialization, hospitalId, video, available)));
    }

    @GetMapping("/doctors/{id}")
    @PreAuthorize("isAuthenticated()")
    @Operation(summary = "Get doctor profile")
    public ResponseEntity<ApiResponse<DoctorResponse>> getDoctor(@PathVariable @Positive Long id) {
        return ResponseEntity.ok(ApiResponse.ok(doctorService.getDoctor(id)));
    }

    @GetMapping("/hospitals")
    @PreAuthorize("isAuthenticated()")
    @Operation(summary = "List hospitals")
    public ResponseEntity<ApiResponse<List<HospitalResponse>>> listHospitals() {
        return ResponseEntity.ok(ApiResponse.ok(doctorService.listHospitals()));
    }
}
