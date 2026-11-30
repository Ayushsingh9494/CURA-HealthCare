package com.cura.appointment.dto;

import com.cura.appointment.entity.AvailabilitySlot;
import com.cura.appointment.entity.SlotType;

import java.time.Instant;

/** Public view of a doctor's availability slot. */
public record SlotResponse(
        Long id,
        Long doctorId,
        Instant startTime,
        Instant endTime,
        SlotType slotType,
        boolean booked
) {
    /** Maps an entity to its response DTO. */
    public static SlotResponse from(AvailabilitySlot s) {
        return new SlotResponse(
                s.getId(), s.getDoctor().getId(), s.getStartTime(), s.getEndTime(), s.getSlotType(), s.isBooked());
    }
}
