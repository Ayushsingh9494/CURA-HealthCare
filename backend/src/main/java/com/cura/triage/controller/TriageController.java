package com.cura.triage.controller;

import com.cura.auth.security.UserPrincipal;
import com.cura.common.dto.ApiResponse;
import com.cura.triage.dto.TriageDtos.AnswerRequest;
import com.cura.triage.dto.TriageDtos.ComplaintResponse;
import com.cura.triage.dto.TriageDtos.SessionResponse;
import com.cura.triage.dto.TriageDtos.StartRequest;
import com.cura.triage.service.TriageService;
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
 * AI-assisted triage interviews (team-trained model; red-flag rules run first).
 * Every result carries the disclaimer "This is AI-assisted guidance and NOT a validated medical diagnosis."
 */
@RestController
@RequestMapping("/api/v1/triage")
@Validated
@PreAuthorize("hasRole('PATIENT')")
@Tag(name = "Triage", description = "AI-assisted symptom triage (educational prototype, not a diagnosis)")
@SecurityRequirement(name = "bearerAuth")
public class TriageController {

    private final TriageService triageService;

    public TriageController(TriageService triageService) {
        this.triageService = triageService;
    }

    @GetMapping("/complaints")
    @Operation(summary = "Main complaints to start from", description = "The 30 most common, most common first")
    public ResponseEntity<ApiResponse<List<ComplaintResponse>>> complaints() {
        return ResponseEntity.ok(ApiResponse.ok(triageService.complaints()));
    }

    @PostMapping("/sessions")
    @Operation(summary = "Start a triage interview", description = "Returns the first question")
    public ResponseEntity<ApiResponse<SessionResponse>> start(
            @AuthenticationPrincipal UserPrincipal principal,
            @Valid @RequestBody StartRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.ok(
                triageService.start(principal.getId(), request), "Triage started"));
    }

    @PostMapping("/sessions/{id}/answers")
    @Operation(summary = "Answer the current question",
            description = "Returns the next question or the result. 409 if the question is not the current one.")
    public ResponseEntity<ApiResponse<SessionResponse>> answer(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable @Positive Long id,
            @Valid @RequestBody AnswerRequest request) {
        return ResponseEntity.ok(ApiResponse.ok(triageService.answer(id, principal.getId(), request)));
    }

    @GetMapping("/sessions/{id}")
    @Operation(summary = "Get one of my triage sessions")
    public ResponseEntity<ApiResponse<SessionResponse>> get(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable @Positive Long id) {
        return ResponseEntity.ok(ApiResponse.ok(triageService.get(id, principal.getId())));
    }

    @GetMapping("/sessions")
    @Operation(summary = "My recent triage sessions")
    public ResponseEntity<ApiResponse<List<SessionResponse>>> list(@AuthenticationPrincipal UserPrincipal principal) {
        return ResponseEntity.ok(ApiResponse.ok(triageService.list(principal.getId())));
    }
}
