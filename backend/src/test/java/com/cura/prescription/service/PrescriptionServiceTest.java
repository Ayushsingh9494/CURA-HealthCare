package com.cura.prescription.service;

import com.cura.common.exception.AccessDeniedException;
import com.cura.common.exception.CuraException;
import com.cura.common.exception.ResourceNotFoundException;
import com.cura.common.storage.FileStorageService;
import com.cura.doctor.entity.Doctor;
import com.cura.emr.entity.MedicalRecord;
import com.cura.emr.service.MedicalRecordService;
import com.cura.emr.service.RecordAccessPolicy;
import com.cura.prescription.dto.ItemRequest;
import com.cura.prescription.dto.PrescriptionResponse;
import com.cura.prescription.dto.VerifyRequest;
import com.cura.prescription.entity.ItemSource;
import com.cura.prescription.entity.OcrStatus;
import com.cura.prescription.entity.Prescription;
import com.cura.prescription.entity.PrescriptionItem;
import com.cura.prescription.entity.VerificationStatus;
import com.cura.prescription.repository.PrescriptionItemRepository;
import com.cura.prescription.repository.PrescriptionRepository;
import com.cura.user.entity.Role;
import com.cura.user.entity.User;
import com.cura.user.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.mock.web.MockMultipartFile;

import java.io.InputStream;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static com.cura.emr.EmrFixtures.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class PrescriptionServiceTest {

    static final byte[] PNG = {(byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A, 0, 0};
    static final Instant NOW = Instant.parse("2026-12-01T06:00:00Z");

    @Mock private PrescriptionRepository prescriptionRepository;
    @Mock private PrescriptionItemRepository itemRepository;
    @Mock private MedicalRecordService recordService;
    @Mock private RecordAccessPolicy policy;
    @Mock private UserRepository userRepository;
    @Mock private FileStorageService storage;

    private PrescriptionService service;
    private User patient;
    private User doctorUser;
    private MedicalRecord record;
    private Prescription prescription;

    @BeforeEach
    void setUp() {
        service = new PrescriptionService(prescriptionRepository, itemRepository, recordService, policy,
                userRepository, storage, new GenericNameLookup(), Clock.fixed(NOW, ZoneOffset.UTC));
        patient = user(PATIENT_A, Role.PATIENT, "Asha");
        Doctor author = doctor(5L, DOCTOR_USER);
        doctorUser = author.getUser();
        record = record(1L, patient, author, false);

        prescription = new Prescription();
        prescription.setId(7L);
        prescription.setRecord(record);
        prescription.setCreatedBy(doctorUser);

        when(policy.canEdit(record, DOCTOR_USER, Role.DOCTOR)).thenReturn(true);
        when(policy.canRead(eq(record), any(), any())).thenReturn(true);
        when(userRepository.findById(DOCTOR_USER)).thenReturn(Optional.of(doctorUser));
        when(userRepository.getReferenceById(DOCTOR_USER)).thenReturn(doctorUser);
        when(prescriptionRepository.findByIdWithLock(7L)).thenReturn(Optional.of(prescription));
        when(prescriptionRepository.findByIdWithDetails(7L)).thenReturn(Optional.of(prescription));
        when(itemRepository.findByPrescriptionId(7L)).thenAnswer(inv -> prescription.getItems());
    }

    private PrescriptionItem ocrItem(long id, String name, double confidence, boolean flagged) {
        PrescriptionItem i = new PrescriptionItem();
        i.setId(id);
        i.setSource(ItemSource.OCR);
        i.setMedicineName(name);
        i.setConfidence(BigDecimal.valueOf(confidence * 100));
        i.setConfidenceFlagged(flagged);
        i.setExtractedText("medicine=" + name);
        prescription.addItem(i);
        return i;
    }

    private static ItemRequest item(String name, boolean excluded) {
        return new ItemRequest(name, "500 mg", "Once daily", "3 days", null, excluded);
    }

    // ── create ────────────────────────────────────────────────────────────

    @Test
    void create_byAuthorWithImage_storesImageOnceAndKeepsOriginalName() {
        when(recordService.requireReadable(1L, DOCTOR_USER, Role.DOCTOR)).thenReturn(record);
        when(storage.store(any(InputStream.class), eq("prescriptions/1"), eq("png"))).thenReturn("prescriptions/1/k.png");
        when(prescriptionRepository.saveAndFlush(any())).thenAnswer(inv -> {
            Prescription p = inv.getArgument(0);
            p.setId(9L);
            return p;
        });

        PrescriptionResponse r = service.create(1L, DOCTOR_USER, Role.DOCTOR, "  note ",
                new MockMultipartFile("image", "C:\\scans\\rx photo.png", "image/png", PNG));

        ArgumentCaptor<Prescription> saved = ArgumentCaptor.forClass(Prescription.class);
        verify(prescriptionRepository).saveAndFlush(saved.capture());
        assertEquals("prescriptions/1/k.png", saved.getValue().getOriginalImagePath());
        assertEquals("rx photo.png", saved.getValue().getOriginalFilename());
        assertEquals("image/png", saved.getValue().getImageContentType());
        assertEquals("note", r.notes());
        assertTrue(r.hasImage());
        assertEquals(OcrStatus.NOT_REQUESTED, r.ocrStatus());
        assertEquals(VerificationStatus.UNVERIFIED, r.verificationStatus());
    }

    @Test
    void create_withoutImage_isAllowedForManualEntry() {
        when(recordService.requireReadable(1L, DOCTOR_USER, Role.DOCTOR)).thenReturn(record);
        when(prescriptionRepository.saveAndFlush(any())).thenAnswer(inv -> inv.getArgument(0));

        assertFalse(service.create(1L, DOCTOR_USER, Role.DOCTOR, null, null).hasImage());
        verifyNoInteractions(storage);
    }

    @Test
    void create_byNonAuthorDoctor_isDenied() {
        when(recordService.requireReadable(1L, OTHER_DOCTOR_USER, Role.DOCTOR)).thenReturn(record);
        when(policy.canEdit(record, OTHER_DOCTOR_USER, Role.DOCTOR)).thenReturn(false);

        assertThrows(AccessDeniedException.class, () -> service.create(1L, OTHER_DOCTOR_USER, Role.DOCTOR, null,
                new MockMultipartFile("image", "rx.png", "image/png", PNG)));
        verifyNoInteractions(storage);
    }

    @Test
    void create_withNonImageFile_isRejected() {
        when(recordService.requireReadable(1L, DOCTOR_USER, Role.DOCTOR)).thenReturn(record);

        assertThrows(CuraException.class, () -> service.create(1L, DOCTOR_USER, Role.DOCTOR, null,
                new MockMultipartFile("image", "rx.png", "image/png", "not an image".getBytes())));
        verifyNoInteractions(storage);
    }

    @Test
    void create_dbFailure_deletesStoredImage() {
        when(recordService.requireReadable(1L, DOCTOR_USER, Role.DOCTOR)).thenReturn(record);
        when(storage.store(any(InputStream.class), any(), any())).thenReturn("prescriptions/1/k.png");
        when(prescriptionRepository.saveAndFlush(any())).thenThrow(new DataIntegrityViolationException("x"));

        assertThrows(DataIntegrityViolationException.class, () -> service.create(1L, DOCTOR_USER, Role.DOCTOR, null,
                new MockMultipartFile("image", "rx.png", "image/png", PNG)));
        verify(storage).delete("prescriptions/1/k.png");
    }

    // ── read visibility ───────────────────────────────────────────────────

    @Test
    void get_patientBeforeVerification_doesNotSeeItemsOrRawText() {
        ocrItem(1, "Dolo 650", 0.96, false);
        prescription.setOcrRawText("raw synthetic text");

        PrescriptionResponse r = service.get(7L, PATIENT_A, Role.PATIENT);

        assertTrue(r.itemsHidden());
        assertTrue(r.items().isEmpty());
        assertNull(r.ocrRawText());
        assertEquals(1, r.itemCount());
    }

    @Test
    void get_patientAfterVerification_seesItems() {
        ocrItem(1, "Dolo 650", 0.96, false);
        prescription.setVerificationStatus(VerificationStatus.VERIFIED);

        PrescriptionResponse r = service.get(7L, PATIENT_A, Role.PATIENT);

        assertFalse(r.itemsHidden());
        assertEquals(1, r.items().size());
    }

    @Test
    void get_patientAfterVerification_doesNotSeeExcludedLines_doctorDoes() {
        ocrItem(1, "Dolo 650", 0.96, false);
        PrescriptionItem rejected = ocrItem(2, "Misread", 0.2, true);
        rejected.setReviewed(true);
        rejected.setExcluded(true);
        prescription.setVerificationStatus(VerificationStatus.VERIFIED);

        assertEquals(List.of("Dolo 650"),
                service.get(7L, PATIENT_A, Role.PATIENT).items().stream().map(i -> i.medicineName()).toList());
        assertEquals(2, service.get(7L, DOCTOR_USER, Role.DOCTOR).items().size());
    }

    @Test
    void get_doctorAlwaysSeesProposedItems() {
        ocrItem(1, "Dolo 650", 0.96, false);
        assertEquals(1, service.get(7L, DOCTOR_USER, Role.DOCTOR).items().size());
    }

    @Test
    void get_byUserWhoCannotReadRecord_isDenied() {
        when(policy.canRead(record, PATIENT_B, Role.PATIENT)).thenReturn(false);
        assertThrows(AccessDeniedException.class, () -> service.get(7L, PATIENT_B, Role.PATIENT));
    }

    @Test
    void list_adminWithoutRecordId_isDenied() {
        assertThrows(AccessDeniedException.class, () -> service.list(null, ADMIN_USER, Role.ADMIN));
    }

    @Test
    void image_whenNoImage_isNotFound() {
        assertThrows(ResourceNotFoundException.class, () -> service.image(7L, PATIENT_A, Role.PATIENT));
    }

    // ── items ─────────────────────────────────────────────────────────────

    @Test
    void addItem_manualLineIsReviewedAndGetsGenericName() {
        PrescriptionResponse r = service.addItem(7L, DOCTOR_USER, Role.DOCTOR, item("Crocin 500", false));

        PrescriptionItem added = prescription.getItems().get(0);
        assertEquals(ItemSource.MANUAL, added.getSource());
        assertTrue(added.isReviewed());
        assertSame(doctorUser, added.getReviewedBy());
        assertEquals(NOW, added.getReviewedAt());
        assertEquals("Paracetamol", added.getGenericName());
        assertEquals(1, r.items().size());
    }

    @Test
    void updateItem_correctionKeepsOcrSnapshotAndMarksReviewed() {
        PrescriptionItem i = ocrItem(3, "Azithral 5OO", 0.58, true);

        service.updateItem(7L, 3L, DOCTOR_USER, Role.DOCTOR, item("Azithral 500", false));

        assertEquals("Azithral 500", i.getMedicineName());
        assertEquals("Azithromycin", i.getGenericName());
        assertEquals("medicine=Azithral 5OO", i.getExtractedText(), "original OCR snapshot must be kept");
        assertTrue(i.isConfidenceFlagged(), "flag is history, not cleared by review");
        assertTrue(i.isReviewed());
        assertSame(doctorUser, i.getReviewedBy());
    }

    @Test
    void updateItem_canExcludeAMisreadLine() {
        PrescriptionItem i = ocrItem(3, "Unreadable", 0.20, true);
        service.updateItem(7L, 3L, DOCTOR_USER, Role.DOCTOR, item("Unreadable", true));
        assertTrue(i.isExcluded());
        assertTrue(i.isReviewed());
    }

    @Test
    void updateItem_notOnThisPrescription_isNotFound() {
        assertThrows(ResourceNotFoundException.class,
                () -> service.updateItem(7L, 99L, DOCTOR_USER, Role.DOCTOR, item("X", false)));
    }

    @Test
    void changes_byNonAuthor_areDenied() {
        when(policy.canEdit(record, OTHER_DOCTOR_USER, Role.DOCTOR)).thenReturn(false);
        ocrItem(1, "Dolo 650", 0.96, false);

        assertThrows(AccessDeniedException.class,
                () -> service.addItem(7L, OTHER_DOCTOR_USER, Role.DOCTOR, item("X", false)));
        assertThrows(AccessDeniedException.class,
                () -> service.updateItem(7L, 1L, OTHER_DOCTOR_USER, Role.DOCTOR, item("X", false)));
        assertThrows(AccessDeniedException.class, () -> service.verify(7L, OTHER_DOCTOR_USER, Role.DOCTOR,
                new VerifyRequest(VerificationStatus.VERIFIED, null)));
    }

    // ── verify ────────────────────────────────────────────────────────────

    @Test
    void verify_withUnreviewedLowConfidenceItem_isRejected() {
        ocrItem(1, "Dolo 650", 0.96, false);
        ocrItem(2, "Azithral 5OO", 0.58, true);

        CuraException e = assertThrows(CuraException.class, () -> service.verify(7L, DOCTOR_USER, Role.DOCTOR,
                new VerifyRequest(VerificationStatus.VERIFIED, null)));
        assertTrue(e.getMessage().contains("1 low-confidence item"));
        assertEquals(VerificationStatus.UNVERIFIED, prescription.getVerificationStatus());
    }

    @Test
    void verify_afterReviewingFlaggedItems_locksPrescription() {
        ocrItem(1, "Dolo 650", 0.96, false);
        ocrItem(2, "Azithral 5OO", 0.58, true);
        service.updateItem(7L, 2L, DOCTOR_USER, Role.DOCTOR, item("Azithral 500", false));

        PrescriptionResponse r = service.verify(7L, DOCTOR_USER, Role.DOCTOR,
                new VerifyRequest(VerificationStatus.VERIFIED, "Checked against image"));

        assertEquals(VerificationStatus.VERIFIED, r.verificationStatus());
        assertSame(doctorUser, prescription.getVerifiedBy());
        assertEquals(NOW, prescription.getVerifiedAt());
        assertThrows(CuraException.class, () -> service.updateItem(7L, 1L, DOCTOR_USER, Role.DOCTOR, item("X", false)),
                "verified prescriptions are locked");
        assertThrows(CuraException.class, () -> service.addItem(7L, DOCTOR_USER, Role.DOCTOR, item("X", false)));
    }

    @Test
    void verify_withNoIncludedItems_isRejected() {
        PrescriptionItem i = ocrItem(1, "Unreadable", 0.2, true);
        i.setReviewed(true);
        i.setExcluded(true);

        assertThrows(CuraException.class, () -> service.verify(7L, DOCTOR_USER, Role.DOCTOR,
                new VerifyRequest(VerificationStatus.VERIFIED, null)));
    }

    @Test
    void flag_requiresNotes_andKeepsPrescriptionEditable() {
        ocrItem(1, "Dolo 650", 0.96, false);
        assertThrows(CuraException.class, () -> service.verify(7L, DOCTOR_USER, Role.DOCTOR,
                new VerifyRequest(VerificationStatus.FLAGGED, "  ")));

        service.verify(7L, DOCTOR_USER, Role.DOCTOR, new VerifyRequest(VerificationStatus.FLAGGED, "Image cropped"));
        assertEquals(VerificationStatus.FLAGGED, prescription.getVerificationStatus());
        assertDoesNotThrow(() -> service.addItem(7L, DOCTOR_USER, Role.DOCTOR, item("Pan 40", false)));
    }

    @Test
    void verify_toUnverified_isRejected() {
        ocrItem(1, "Dolo 650", 0.96, false);
        assertThrows(CuraException.class, () -> service.verify(7L, DOCTOR_USER, Role.DOCTOR,
                new VerifyRequest(VerificationStatus.UNVERIFIED, null)));
    }

    @Test
    void verify_whileOcrRunning_isRejected() {
        ocrItem(1, "Dolo 650", 0.96, false);
        prescription.setOcrStatus(OcrStatus.PROCESSING);
        assertThrows(CuraException.class, () -> service.verify(7L, DOCTOR_USER, Role.DOCTOR,
                new VerifyRequest(VerificationStatus.VERIFIED, null)));
    }

    @Test
    void nothingIsVerifiedWithoutExplicitAction() {
        ocrItem(1, "Dolo 650", 0.99, false);
        service.addItem(7L, DOCTOR_USER, Role.DOCTOR, item("Pan 40", false));
        assertEquals(VerificationStatus.UNVERIFIED, prescription.getVerificationStatus());
        assertNull(prescription.getVerifiedBy());
        assertEquals(new ArrayList<>(List.of("Dolo 650", "Pan 40")),
                prescription.getItems().stream().map(PrescriptionItem::getMedicineName).toList());
    }
}
