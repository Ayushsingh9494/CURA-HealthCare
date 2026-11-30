package com.cura.doctor.dto;

import com.cura.doctor.entity.Hospital;

/** Public view of a hospital. */
public record HospitalResponse(
        Long id,
        String name,
        String address,
        Double latitude,
        Double longitude,
        String phone,
        String email,
        boolean emergencyCapable
) {
    /** Maps an entity to its response DTO; returns {@code null} for a {@code null} hospital. */
    public static HospitalResponse from(Hospital h) {
        if (h == null) {
            return null;
        }
        return new HospitalResponse(
                h.getId(), h.getName(), h.getAddress(), h.getLatitude(), h.getLongitude(),
                h.getPhone(), h.getEmail(), h.isEmergencyCapable());
    }
}
