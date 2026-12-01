package com.cura.notification.controller;

import com.cura.auth.security.UserPrincipal;
import com.cura.common.dto.ApiResponse;
import com.cura.notification.dto.NotificationResponse;
import com.cura.notification.service.NotificationService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.constraints.Positive;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

/** The signed-in user's in-app notifications. */
@RestController
@RequestMapping("/api/v1/notifications")
@Validated
@PreAuthorize("isAuthenticated()")
@Tag(name = "Notifications", description = "In-app notifications (mock delivery channel)")
@SecurityRequirement(name = "bearerAuth")
public class NotificationController {

    private final NotificationService notificationService;

    public NotificationController(NotificationService notificationService) {
        this.notificationService = notificationService;
    }

    @GetMapping
    @Operation(summary = "List my notifications", description = "Newest first, up to 50")
    public ResponseEntity<ApiResponse<List<NotificationResponse>>> list(@AuthenticationPrincipal UserPrincipal principal) {
        return ResponseEntity.ok(ApiResponse.ok(notificationService.list(principal.getId())));
    }

    @GetMapping("/unread-count")
    @Operation(summary = "Unread notification count")
    public ResponseEntity<ApiResponse<Map<String, Long>>> unreadCount(@AuthenticationPrincipal UserPrincipal principal) {
        return ResponseEntity.ok(ApiResponse.ok(Map.of("count", notificationService.unreadCount(principal.getId()))));
    }

    @PutMapping("/{id}/read")
    @Operation(summary = "Mark one notification read")
    public ResponseEntity<ApiResponse<NotificationResponse>> markRead(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable @Positive Long id) {
        return ResponseEntity.ok(ApiResponse.ok(notificationService.markRead(id, principal.getId())));
    }

    @PutMapping("/read-all")
    @Operation(summary = "Mark all my notifications read")
    public ResponseEntity<ApiResponse<Map<String, Integer>>> markAllRead(@AuthenticationPrincipal UserPrincipal principal) {
        return ResponseEntity.ok(ApiResponse.ok(Map.of("updated", notificationService.markAllRead(principal.getId()))));
    }
}
