package com.cura.emr.service;

import com.cura.appointment.repository.AppointmentRepository;
import com.cura.doctor.entity.Doctor;
import com.cura.doctor.repository.DoctorRepository;
import com.cura.emr.entity.MedicalRecord;
import com.cura.user.entity.Role;
import com.cura.user.entity.User;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Optional;

import static com.cura.emr.EmrFixtures.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class RecordAccessPolicyTest {

    @Mock private DoctorRepository doctorRepository;
    @Mock private AppointmentRepository appointmentRepository;

    private RecordAccessPolicy policy;
    private User patientA;
    private Doctor author;
    private Doctor otherDoctor;

    @BeforeEach
    void setUp() {
        policy = new RecordAccessPolicy(doctorRepository, appointmentRepository);
        patientA = user(PATIENT_A, Role.PATIENT, "Asha");
        author = doctor(5L, DOCTOR_USER);
        otherDoctor = doctor(6L, OTHER_DOCTOR_USER);
    }

    @Test
    void patient_readsOwnRecords_includingConfidential() {
        assertTrue(policy.canRead(record(1L, patientA, author, false), PATIENT_A, Role.PATIENT));
        assertTrue(policy.canRead(record(2L, patientA, author, true), PATIENT_A, Role.PATIENT));
    }

    @Test
    void patientB_cannotReadPatientA_record() {
        assertFalse(policy.canRead(record(1L, patientA, author, false), PATIENT_B, Role.PATIENT));
    }

    @Test
    void authoringDoctor_readsConfidentialRecord() {
        when(doctorRepository.findByUserId(DOCTOR_USER)).thenReturn(Optional.of(author));
        assertTrue(policy.canRead(record(1L, patientA, author, true), DOCTOR_USER, Role.DOCTOR));
    }

    @Test
    void treatingDoctor_readsNonConfidential_butNotConfidential() {
        when(doctorRepository.findByUserId(OTHER_DOCTOR_USER)).thenReturn(Optional.of(otherDoctor));
        when(appointmentRepository.existsByDoctorIdAndPatientIdAndStatusIn(eq(6L), eq(PATIENT_A), any()))
                .thenReturn(true);

        assertTrue(policy.canRead(record(1L, patientA, author, false), OTHER_DOCTOR_USER, Role.DOCTOR));
        assertFalse(policy.canRead(record(2L, patientA, author, true), OTHER_DOCTOR_USER, Role.DOCTOR));
    }

    @Test
    void doctorWithoutCareRelationship_cannotRead() {
        when(doctorRepository.findByUserId(OTHER_DOCTOR_USER)).thenReturn(Optional.of(otherDoctor));
        when(appointmentRepository.existsByDoctorIdAndPatientIdAndStatusIn(eq(6L), eq(PATIENT_A), any()))
                .thenReturn(false);

        assertFalse(policy.canRead(record(1L, patientA, author, false), OTHER_DOCTOR_USER, Role.DOCTOR));
    }

    @Test
    void careRelationship_onlyCountsConfirmedOrCompleted() {
        assertEquals(2, RecordAccessPolicy.CARE_STATUSES.size());
        assertTrue(RecordAccessPolicy.CARE_STATUSES.contains(com.cura.appointment.entity.AppointmentStatus.CONFIRMED));
        assertTrue(RecordAccessPolicy.CARE_STATUSES.contains(com.cura.appointment.entity.AppointmentStatus.COMPLETED));
    }

    @Test
    void admin_readsOnlyNonConfidential() {
        assertTrue(policy.canRead(record(1L, patientA, author, false), ADMIN_USER, Role.ADMIN));
        assertFalse(policy.canRead(record(2L, patientA, author, true), ADMIN_USER, Role.ADMIN));
    }

    @Test
    void responder_cannotRead() {
        assertFalse(policy.canRead(record(1L, patientA, author, false), 30L, Role.RESPONDER));
    }

    @Test
    void onlyAuthor_canEdit() {
        MedicalRecord r = record(1L, patientA, author, false);
        assertTrue(policy.canEdit(r, DOCTOR_USER, Role.DOCTOR));
        assertFalse(policy.canEdit(r, OTHER_DOCTOR_USER, Role.DOCTOR));
        assertFalse(policy.canEdit(r, PATIENT_A, Role.PATIENT));
        assertFalse(policy.canEdit(r, ADMIN_USER, Role.ADMIN));
    }

    @Test
    void ownerPatientAndAuthor_canUpload_othersCannot() {
        MedicalRecord r = record(1L, patientA, author, false);
        assertTrue(policy.canUpload(r, PATIENT_A, Role.PATIENT));
        assertTrue(policy.canUpload(r, DOCTOR_USER, Role.DOCTOR));
        assertFalse(policy.canUpload(r, PATIENT_B, Role.PATIENT));
        assertFalse(policy.canUpload(r, OTHER_DOCTOR_USER, Role.DOCTOR));
        assertFalse(policy.canUpload(r, ADMIN_USER, Role.ADMIN));
    }
}
