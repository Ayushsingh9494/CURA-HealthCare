package com.cura.emr.dto;

import com.cura.audit.AuditableResource;
import com.cura.doctor.dto.DoctorResponse;
import com.cura.emr.entity.MedicalRecord;
import com.cura.user.entity.User;
import com.cura.user.entity.UserProfile;

import java.time.Instant;
import java.time.LocalDate;

/** Medical record as returned to an authorised reader. */
public record MedicalRecordResponse(
        Long id,
        Long patientId,
        String patientName,
        Long doctorId,
        Long doctorUserId,
        String doctorName,
        String specialization,
        Long appointmentId,
        Instant appointmentTime,
        String title,
        String diagnosis,
        String clinicalNotes,
        LocalDate followUpDate,
        boolean confidential,
        long attachmentCount,
        Instant createdAt,
        Instant updatedAt
) implements AuditableResource {

    /** Maps an entity (inside a transaction) to its DTO. */
    public static MedicalRecordResponse from(MedicalRecord r, long attachmentCount) {
        var doctor = r.getDoctor();
        var appointment = r.getAppointment();
        return new MedicalRecordResponse(
                r.getId(),
                r.getPatient().getId(),
                name(r.getPatient()),
                doctor != null ? doctor.getId() : null,
                doctor != null ? doctor.getUser().getId() : null,
                doctor != null ? DoctorResponse.displayName(doctor) : null,
                doctor != null ? doctor.getSpecialization() : null,
                appointment != null ? appointment.getId() : null,
                appointment != null ? appointment.getSlot().getStartTime() : null,
                r.getTitle(),
                r.getDiagnosis(),
                r.getClinicalNotes(),
                r.getFollowUpDate(),
                r.isConfidential(),
                attachmentCount,
                r.getCreatedAt(),
                r.getUpdatedAt());
    }

    private static String name(User u) {
        UserProfile p = u.getProfile();
        return p != null ? (p.getFirstName() + " " + p.getLastName()).trim() : null;
    }

    @Override
    public Long auditResourceId() {
        return id;
    }
}
