package com.cura.emr.service;

import com.cura.appointment.entity.Appointment;
import com.cura.appointment.entity.AppointmentStatus;
import com.cura.appointment.repository.AppointmentRepository;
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
import com.cura.user.entity.User;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import static com.cura.emr.EmrFixtures.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class MedicalRecordServiceTest {

    @Mock private MedicalRecordRepository recordRepository;
    @Mock private RecordAttachmentRepository attachmentRepository;
    @Mock private AppointmentRepository appointmentRepository;
    @Mock private RecordAccessPolicy policy;

    private MedicalRecordService service;
    private User patientA;
    private Doctor author;

    @BeforeEach
    void setUp() {
        service = new MedicalRecordService(recordRepository, attachmentRepository, appointmentRepository, policy);
        patientA = user(PATIENT_A, Role.PATIENT, "Asha");
        author = doctor(5L, DOCTOR_USER);
    }

    private static CreateRecordRequest createReq(Long appointmentId) {
        return new CreateRecordRequest(appointmentId, "  Follow-up visit ", " Hypertension (synthetic) ", "  ",
                LocalDate.parse("2026-12-20"), true);
    }

    // ── create ────────────────────────────────────────────────────────────

    @Test
    void create_forOwnConfirmedAppointment_derivesPatientAndDoctorFromAppointment() {
        Appointment appt = appointment(300L, patientA, author, AppointmentStatus.CONFIRMED);
        when(appointmentRepository.findByIdWithDetails(300L)).thenReturn(Optional.of(appt));
        when(recordRepository.save(any(MedicalRecord.class))).thenAnswer(inv -> {
            MedicalRecord r = inv.getArgument(0);
            r.setId(1L);
            return r;
        });

        MedicalRecordResponse r = service.createRecord(DOCTOR_USER, createReq(300L));

        ArgumentCaptor<MedicalRecord> saved = ArgumentCaptor.forClass(MedicalRecord.class);
        verify(recordRepository).save(saved.capture());
        assertSame(patientA, saved.getValue().getPatient());
        assertSame(author, saved.getValue().getDoctor());
        assertEquals("Follow-up visit", r.title());
        assertEquals("Hypertension (synthetic)", r.diagnosis());
        assertNull(r.clinicalNotes(), "blank notes are stored as null");
        assertTrue(r.confidential());
        assertEquals(300L, r.appointmentId());
    }

    @Test
    void create_forCompletedAppointment_isAllowed() {
        when(appointmentRepository.findByIdWithDetails(300L))
                .thenReturn(Optional.of(appointment(300L, patientA, author, AppointmentStatus.COMPLETED)));
        when(recordRepository.save(any(MedicalRecord.class))).thenAnswer(inv -> inv.getArgument(0));

        assertNotNull(service.createRecord(DOCTOR_USER, createReq(300L)));
    }

    @Test
    void create_forAnotherDoctorsAppointment_isDenied() {
        when(appointmentRepository.findByIdWithDetails(300L))
                .thenReturn(Optional.of(appointment(300L, patientA, author, AppointmentStatus.CONFIRMED)));

        assertThrows(AccessDeniedException.class, () -> service.createRecord(OTHER_DOCTOR_USER, createReq(300L)));
        verify(recordRepository, never()).save(any());
    }

    @Test
    void create_forPendingOrCancelledAppointment_isRejected() {
        for (AppointmentStatus s : List.of(AppointmentStatus.PENDING, AppointmentStatus.CANCELLED, AppointmentStatus.NO_SHOW)) {
            when(appointmentRepository.findByIdWithDetails(300L))
                    .thenReturn(Optional.of(appointment(300L, patientA, author, s)));
            assertThrows(CuraException.class, () -> service.createRecord(DOCTOR_USER, createReq(300L)), s.name());
        }
        verify(recordRepository, never()).save(any());
    }

    @Test
    void create_missingAppointment_throwsNotFound() {
        when(appointmentRepository.findByIdWithDetails(404L)).thenReturn(Optional.empty());
        assertThrows(ResourceNotFoundException.class, () -> service.createRecord(DOCTOR_USER, createReq(404L)));
    }

    // ── read ──────────────────────────────────────────────────────────────

    @Test
    void get_allowedReader_returnsRecordWithAttachmentCount() {
        MedicalRecord rec = record(1L, patientA, author, false);
        when(recordRepository.findByIdWithDetails(1L)).thenReturn(Optional.of(rec));
        when(policy.canRead(rec, PATIENT_A, Role.PATIENT)).thenReturn(true);
        when(attachmentRepository.countByRecordId(1L)).thenReturn(2L);

        MedicalRecordResponse r = service.getRecord(1L, PATIENT_A, Role.PATIENT);

        assertEquals(1L, r.id());
        assertEquals(2L, r.attachmentCount());
    }

    @Test
    void get_patientBReadingPatientA_isDenied() {
        MedicalRecord rec = record(1L, patientA, author, false);
        when(recordRepository.findByIdWithDetails(1L)).thenReturn(Optional.of(rec));
        when(policy.canRead(rec, PATIENT_B, Role.PATIENT)).thenReturn(false);

        assertThrows(AccessDeniedException.class, () -> service.getRecord(1L, PATIENT_B, Role.PATIENT));
    }

    @Test
    void get_missing_throwsNotFound() {
        when(recordRepository.findByIdWithDetails(9L)).thenReturn(Optional.empty());
        assertThrows(ResourceNotFoundException.class, () -> service.getRecord(9L, PATIENT_A, Role.PATIENT));
    }

    // ── list ──────────────────────────────────────────────────────────────

    @Test
    void list_patient_returnsOwnRecords() {
        when(recordRepository.findByPatientIdWithDetails(PATIENT_A))
                .thenReturn(List.of(record(1L, patientA, author, true)));

        assertEquals(1, service.listRecords(PATIENT_A, Role.PATIENT, null).size());
    }

    @Test
    void list_patientAskingForAnotherPatient_isDenied() {
        assertThrows(AccessDeniedException.class, () -> service.listRecords(PATIENT_A, Role.PATIENT, PATIENT_B));
        verifyNoInteractions(recordRepository);
    }

    @Test
    void list_doctorWithoutPatientId_returnsAuthoredRecords() {
        when(policy.doctorFor(DOCTOR_USER)).thenReturn(Optional.of(author));
        when(recordRepository.findByDoctorIdWithDetails(5L)).thenReturn(List.of(record(1L, patientA, author, false)));

        assertEquals(1, service.listRecords(DOCTOR_USER, Role.DOCTOR, null).size());
    }

    @Test
    void list_doctorPatientHistory_requiresCareRelationship() {
        when(policy.doctorFor(DOCTOR_USER)).thenReturn(Optional.of(author));
        when(policy.hasCareRelationship(5L, PATIENT_A)).thenReturn(false);

        assertThrows(AccessDeniedException.class, () -> service.listRecords(DOCTOR_USER, Role.DOCTOR, PATIENT_A));
        verify(recordRepository, never()).findVisibleToDoctor(any(), any());
    }

    @Test
    void list_doctorPatientHistory_withCareRelationship_usesVisibilityQuery() {
        when(policy.doctorFor(DOCTOR_USER)).thenReturn(Optional.of(author));
        when(policy.hasCareRelationship(5L, PATIENT_A)).thenReturn(true);
        when(recordRepository.findVisibleToDoctor(PATIENT_A, 5L)).thenReturn(List.of());

        assertTrue(service.listRecords(DOCTOR_USER, Role.DOCTOR, PATIENT_A).isEmpty());
        verify(recordRepository).findVisibleToDoctor(PATIENT_A, 5L);
    }

    @Test
    void list_admin_isDenied() {
        assertThrows(AccessDeniedException.class, () -> service.listRecords(ADMIN_USER, Role.ADMIN, null));
    }

    // ── update ────────────────────────────────────────────────────────────

    @Test
    void update_byAuthor_replacesFields() {
        MedicalRecord rec = record(1L, patientA, author, false);
        when(recordRepository.findByIdWithDetails(1L)).thenReturn(Optional.of(rec));
        when(policy.canEdit(rec, DOCTOR_USER, Role.DOCTOR)).thenReturn(true);

        MedicalRecordResponse r = service.updateRecord(1L, DOCTOR_USER, Role.DOCTOR,
                new UpdateRecordRequest("Revised", "Dx", "Notes", null, true));

        assertEquals("Revised", r.title());
        assertTrue(rec.isConfidential());
    }

    @Test
    void update_byNonAuthor_isDeniedAndUnchanged() {
        MedicalRecord rec = record(1L, patientA, author, false);
        when(recordRepository.findByIdWithDetails(1L)).thenReturn(Optional.of(rec));
        when(policy.canEdit(rec, OTHER_DOCTOR_USER, Role.DOCTOR)).thenReturn(false);

        assertThrows(AccessDeniedException.class, () -> service.updateRecord(1L, OTHER_DOCTOR_USER, Role.DOCTOR,
                new UpdateRecordRequest("Hijacked", null, null, null, false)));
        assertEquals("Synthetic consultation", rec.getTitle());
    }
}
