package com.cura.emr.service;

import com.cura.appointment.entity.Appointment;
import com.cura.appointment.repository.AppointmentRepository;
import com.cura.audit.Audited;
import com.cura.common.exception.AccessDeniedException;
import com.cura.common.exception.CuraException;
import com.cura.common.exception.ResourceNotFoundException;
import com.cura.doctor.entity.Doctor;
import com.cura.emr.dto.CreateRecordRequest;
import com.cura.emr.dto.MedicalRecordResponse;
import com.cura.emr.dto.UpdateRecordRequest;
import com.cura.emr.entity.MedicalRecord;
import com.cura.emr.repository.MedicalRecordRepository;
import com.cura.emr.repository.RecordAttachmentRepository;
import com.cura.user.entity.Role;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Objects;

/**
 * Creating, reading and updating medical records. Access rules live in {@link RecordAccessPolicy};
 * every read and write is audited via {@link Audited}. Record contents are never logged.
 */
@Service
public class MedicalRecordService {

    private static final Logger log = LoggerFactory.getLogger(MedicalRecordService.class);
    static final String RESOURCE = "MEDICAL_RECORD";

    private final MedicalRecordRepository recordRepository;
    private final RecordAttachmentRepository attachmentRepository;
    private final AppointmentRepository appointmentRepository;
    private final RecordAccessPolicy policy;

    public MedicalRecordService(MedicalRecordRepository recordRepository,
                                RecordAttachmentRepository attachmentRepository,
                                AppointmentRepository appointmentRepository,
                                RecordAccessPolicy policy) {
        this.recordRepository = recordRepository;
        this.attachmentRepository = attachmentRepository;
        this.appointmentRepository = appointmentRepository;
        this.policy = policy;
    }

    /**
     * Creates a record for one of the calling doctor's appointments. The patient and doctor
     * are taken from the appointment, which must be CONFIRMED or COMPLETED.
     *
     * @throws ResourceNotFoundException if the appointment does not exist
     * @throws AccessDeniedException     if the caller is not the appointment's doctor
     * @throws CuraException             if the appointment is not CONFIRMED or COMPLETED (422)
     */
    @Transactional
    @Audited(action = "RECORD_CREATE", resourceType = RESOURCE)
    public MedicalRecordResponse createRecord(Long doctorUserId, CreateRecordRequest request) {
        Appointment appointment = appointmentRepository.findByIdWithDetails(request.appointmentId())
                .orElseThrow(() -> new ResourceNotFoundException("Appointment", request.appointmentId()));

        Doctor doctor = appointment.getDoctor();
        if (!Objects.equals(doctor.getUser().getId(), doctorUserId)) {
            throw new AccessDeniedException("You can only write records for your own appointments");
        }
        if (!RecordAccessPolicy.CARE_STATUSES.contains(appointment.getStatus())) {
            throw new CuraException("Records can only be written for CONFIRMED or COMPLETED appointments");
        }

        MedicalRecord record = new MedicalRecord();
        record.setPatient(appointment.getPatient());
        record.setDoctor(doctor);
        record.setAppointment(appointment);
        apply(record, request.title(), request.diagnosis(), request.clinicalNotes(),
                request.followUpDate(), request.confidential());

        MedicalRecord saved = recordRepository.save(record);
        log.info("Medical record {} created for appointment {}", saved.getId(), appointment.getId());
        return MedicalRecordResponse.from(saved, 0);
    }

    /**
     * Returns one record if the caller may read it.
     *
     * @throws ResourceNotFoundException if it does not exist
     * @throws AccessDeniedException     if the caller may not read it
     */
    @Transactional(readOnly = true)
    @Audited(action = "RECORD_READ", resourceType = RESOURCE, idArg = 0)
    public MedicalRecordResponse getRecord(Long recordId, Long userId, Role role) {
        MedicalRecord record = requireReadable(recordId, userId, role);
        return MedicalRecordResponse.from(record, attachmentRepository.countByRecordId(recordId));
    }

    /**
     * Lists records visible to the caller.
     * <ul>
     *   <li>PATIENT: their own records ({@code patientId} must be absent or their own id).</li>
     *   <li>DOCTOR without {@code patientId}: records they wrote.</li>
     *   <li>DOCTOR with {@code patientId}: that patient's history (their own + non-confidential records),
     *       only with a care relationship.</li>
     * </ul>
     *
     * @throws AccessDeniedException for other roles or patients without a care relationship
     */
    @Transactional(readOnly = true)
    @Audited(action = "RECORD_LIST", resourceType = "PATIENT_RECORDS", idArg = 2) // id = patient whose history was listed
    public List<MedicalRecordResponse> listRecords(Long userId, Role role, Long patientId) {
        List<MedicalRecord> records = switch (role) {
            case PATIENT -> {
                if (patientId != null && !patientId.equals(userId)) {
                    throw new AccessDeniedException("Patients can only list their own records");
                }
                yield recordRepository.findByPatientIdWithDetails(userId);
            }
            case DOCTOR -> {
                Doctor doctor = policy.doctorFor(userId).orElse(null);
                if (doctor == null) {
                    yield List.of();
                }
                if (patientId == null) {
                    yield recordRepository.findByDoctorIdWithDetails(doctor.getId());
                }
                if (!policy.hasCareRelationship(doctor.getId(), patientId)) {
                    throw new AccessDeniedException("You have no confirmed or completed appointment with this patient");
                }
                yield recordRepository.findVisibleToDoctor(patientId, doctor.getId());
            }
            default -> throw new AccessDeniedException("Only patients and doctors can list records");
        };
        return records.stream()
                .map(r -> MedicalRecordResponse.from(r, attachmentRepository.countByRecordId(r.getId())))
                .toList();
    }

    /**
     * Updates a record. Only the doctor who wrote it may edit it.
     *
     * @throws ResourceNotFoundException if it does not exist
     * @throws AccessDeniedException     if the caller is not the authoring doctor
     */
    @Transactional
    @Audited(action = "RECORD_UPDATE", resourceType = RESOURCE, idArg = 0)
    public MedicalRecordResponse updateRecord(Long recordId, Long userId, Role role, UpdateRecordRequest request) {
        MedicalRecord record = recordRepository.findByIdWithDetails(recordId)
                .orElseThrow(() -> new ResourceNotFoundException("Medical record", recordId));
        if (!policy.canEdit(record, userId, role)) {
            throw new AccessDeniedException("Only the doctor who wrote this record can edit it");
        }
        apply(record, request.title(), request.diagnosis(), request.clinicalNotes(),
                request.followUpDate(), request.confidential());
        log.info("Medical record {} updated", recordId);
        return MedicalRecordResponse.from(record, attachmentRepository.countByRecordId(recordId));
    }

    /**
     * Loads a record and checks read access. Shared with {@link AttachmentService}.
     *
     * @throws ResourceNotFoundException if it does not exist
     * @throws AccessDeniedException     if the caller may not read it
     */
    @Transactional(readOnly = true)
    public MedicalRecord requireReadable(Long recordId, Long userId, Role role) {
        MedicalRecord record = recordRepository.findByIdWithDetails(recordId)
                .orElseThrow(() -> new ResourceNotFoundException("Medical record", recordId));
        if (!policy.canRead(record, userId, role)) {
            throw new AccessDeniedException("You do not have access to this record");
        }
        return record;
    }

    private static void apply(MedicalRecord r, String title, String diagnosis, String notes,
                              java.time.LocalDate followUp, boolean confidential) {
        r.setTitle(title.trim());
        r.setDiagnosis(trimToNull(diagnosis));
        r.setClinicalNotes(trimToNull(notes));
        r.setFollowUpDate(followUp);
        r.setConfidential(confidential);
    }

    private static String trimToNull(String s) {
        if (s == null) {
            return null;
        }
        String t = s.trim();
        return t.isEmpty() ? null : t;
    }
}
