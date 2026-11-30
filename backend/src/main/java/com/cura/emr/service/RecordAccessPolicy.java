package com.cura.emr.service;

import com.cura.appointment.entity.AppointmentStatus;
import com.cura.appointment.repository.AppointmentRepository;
import com.cura.doctor.entity.Doctor;
import com.cura.doctor.repository.DoctorRepository;
import com.cura.emr.entity.MedicalRecord;
import com.cura.user.entity.Role;
import org.springframework.stereotype.Component;

import java.util.EnumSet;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

/**
 * Single place that decides who may read or write a medical record.
 *
 * <ul>
 *   <li><b>Patient</b>: reads their own records (including confidential ones).</li>
 *   <li><b>Doctor</b>: reads records they wrote; reads a patient's <em>non-confidential</em> records only while
 *       they have a care relationship (a CONFIRMED or COMPLETED appointment) with that patient.</li>
 *   <li><b>Admin</b>: reads non-confidential records (every read is audited).</li>
 *   <li>Only the authoring doctor may edit a record.</li>
 * </ul>
 */
@Component
public class RecordAccessPolicy {

    /** Appointment statuses that establish a doctor–patient care relationship. */
    static final Set<AppointmentStatus> CARE_STATUSES = EnumSet.of(AppointmentStatus.CONFIRMED, AppointmentStatus.COMPLETED);

    private final DoctorRepository doctorRepository;
    private final AppointmentRepository appointmentRepository;

    public RecordAccessPolicy(DoctorRepository doctorRepository, AppointmentRepository appointmentRepository) {
        this.doctorRepository = doctorRepository;
        this.appointmentRepository = appointmentRepository;
    }

    /** Whether the user may read the record and its attachments. */
    public boolean canRead(MedicalRecord record, Long userId, Role role) {
        return switch (role) {
            case PATIENT -> Objects.equals(record.getPatient().getId(), userId);
            case DOCTOR -> doctorFor(userId)
                    .map(d -> isAuthor(record, d)
                            || (!record.isConfidential() && hasCareRelationship(d.getId(), record.getPatient().getId())))
                    .orElse(false);
            case ADMIN -> !record.isConfidential();
            default -> false;
        };
    }

    /** Whether the user is the doctor who wrote the record (the only one allowed to edit it). */
    public boolean canEdit(MedicalRecord record, Long userId, Role role) {
        return role == Role.DOCTOR && record.getDoctor() != null
                && Objects.equals(record.getDoctor().getUser().getId(), userId);
    }

    /** Whether the user may attach files: the record's patient or its authoring doctor. */
    public boolean canUpload(MedicalRecord record, Long userId, Role role) {
        return (role == Role.PATIENT && Objects.equals(record.getPatient().getId(), userId))
                || canEdit(record, userId, role);
    }

    /** Whether the doctor currently has a care relationship with the patient. */
    public boolean hasCareRelationship(Long doctorId, Long patientId) {
        return appointmentRepository.existsByDoctorIdAndPatientIdAndStatusIn(doctorId, patientId, CARE_STATUSES);
    }

    /** The doctor profile linked to a user account, if any. */
    public Optional<Doctor> doctorFor(Long userId) {
        return doctorRepository.findByUserId(userId);
    }

    private static boolean isAuthor(MedicalRecord record, Doctor doctor) {
        return record.getDoctor() != null && Objects.equals(record.getDoctor().getId(), doctor.getId());
    }
}
