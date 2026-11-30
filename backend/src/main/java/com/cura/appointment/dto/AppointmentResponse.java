package com.cura.appointment.dto;

import com.cura.appointment.entity.Appointment;
import com.cura.appointment.entity.AppointmentStatus;
import com.cura.appointment.entity.SlotType;
import com.cura.doctor.dto.DoctorResponse;
import com.cura.user.entity.User;
import com.cura.user.entity.UserProfile;

import java.time.Instant;

/** Appointment view returned to the patient or doctor participating in it. */
public record AppointmentResponse(
        Long id,
        Long patientId,
        String patientName,
        Long doctorId,
        String doctorName,
        String specialization,
        String hospitalName,
        Long slotId,
        Instant startTime,
        Instant endTime,
        SlotType appointmentType,
        AppointmentStatus status,
        String reason,
        String patientNotes,
        String doctorNotes,
        String videoRoomId,
        Instant createdAt,
        Instant updatedAt
) {
    /** Maps an entity (associations must be loadable, i.e. inside a transaction) to its DTO. */
    public static AppointmentResponse from(Appointment a) {
        var doctor = a.getDoctor();
        var slot = a.getSlot();
        return new AppointmentResponse(
                a.getId(),
                a.getPatient().getId(),
                patientName(a.getPatient()),
                doctor.getId(),
                DoctorResponse.displayName(doctor),
                doctor.getSpecialization(),
                doctor.getHospital() != null ? doctor.getHospital().getName() : null,
                slot.getId(),
                slot.getStartTime(),
                slot.getEndTime(),
                a.getAppointmentType(),
                a.getStatus(),
                a.getReason(),
                a.getPatientNotes(),
                a.getDoctorNotes(),
                a.getVideoRoomId(),
                a.getCreatedAt(),
                a.getUpdatedAt());
    }

    private static String patientName(User patient) {
        UserProfile p = patient.getProfile();
        return p != null ? (p.getFirstName() + " " + p.getLastName()).trim() : null;
    }
}
