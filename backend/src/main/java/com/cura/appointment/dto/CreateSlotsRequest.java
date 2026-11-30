package com.cura.appointment.dto;

import com.cura.appointment.entity.SlotType;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

import java.time.Instant;

/**
 * Request body for {@code POST /api/v1/doctors/me/slots}.
 *
 * <p>Creates {@code count} back-to-back slots of {@code durationMinutes} each, starting at
 * {@code startTime} (ISO-8601 instant, e.g. {@code 2026-12-10T04:30:00Z}).
 */
public record CreateSlotsRequest(
        @NotNull(message = "startTime is required")
        Instant startTime,

        @NotNull(message = "durationMinutes is required")
        @Min(value = 10, message = "durationMinutes must be at least 10")
        @Max(value = 120, message = "durationMinutes must be at most 120")
        Integer durationMinutes,

        @NotNull(message = "count is required")
        @Min(value = 1, message = "count must be at least 1")
        @Max(value = 16, message = "count must be at most 16")
        Integer count,

        @NotNull(message = "slotType is required")
        SlotType slotType
) {
}
