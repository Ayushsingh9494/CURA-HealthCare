package com.cura.prescription.service;

import com.cura.common.exception.AccessDeniedException;
import com.cura.common.exception.ConflictException;
import com.cura.common.exception.CuraException;
import com.cura.common.storage.FileStorageService;
import com.cura.doctor.entity.Doctor;
import com.cura.emr.entity.MedicalRecord;
import com.cura.prescription.dto.PrescriptionResponse;
import com.cura.prescription.entity.ItemSource;
import com.cura.prescription.entity.OcrStatus;
import com.cura.prescription.entity.Prescription;
import com.cura.prescription.entity.PrescriptionItem;
import com.cura.prescription.entity.VerificationStatus;
import com.cura.prescription.ocr.MockOcrProvider;
import com.cura.prescription.ocr.OcrException;
import com.cura.prescription.ocr.OcrProvider;
import com.cura.prescription.repository.PrescriptionRepository;
import com.cura.user.entity.Role;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.transaction.PlatformTransactionManager;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

import static com.cura.emr.EmrFixtures.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class PrescriptionOcrServiceTest {

    static final byte[] PNG = {(byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A, 0, 0};

    @Mock private PrescriptionRepository prescriptionRepository;
    @Mock private PrescriptionService prescriptionService;
    @Mock private FileStorageService storage;
    @Mock private PlatformTransactionManager txManager;

    private Prescription prescription;

    @BeforeEach
    void setUp() {
        Doctor author = doctor(5L, DOCTOR_USER);
        MedicalRecord record = record(1L, user(PATIENT_A, Role.PATIENT, "Asha"), author, false);
        prescription = new Prescription();
        prescription.setId(7L);
        prescription.setRecord(record);
        prescription.setOriginalImagePath("prescriptions/1/k.png");
        prescription.setOriginalFilename("rx.png");
        prescription.setImageContentType("image/png");

        when(prescriptionService.requireEditable(7L, DOCTOR_USER, Role.DOCTOR)).thenReturn(prescription);
        when(prescriptionRepository.findByIdWithLock(7L)).thenReturn(Optional.of(prescription));
        when(storage.load("prescriptions/1/k.png")).thenReturn(new ByteArrayResource(PNG));
        when(prescriptionService.toResponse(any(), any())).thenAnswer(inv ->
                PrescriptionResponse.from(inv.getArgument(0), prescription.getItems(), false));
    }

    private PrescriptionOcrService service(OcrProvider provider) {
        return new PrescriptionOcrService(prescriptionRepository, prescriptionService, storage, provider,
                new GenericNameLookup(), txManager, Clock.fixed(Instant.parse("2026-12-01T06:00:00Z"), ZoneOffset.UTC), 0.75);
    }

    @Test
    void success_storesUnverifiedItemsAndFlagsLowConfidence() {
        PrescriptionResponse r = service(new MockOcrProvider()).runOcr(7L, DOCTOR_USER, Role.DOCTOR);

        assertEquals(OcrStatus.COMPLETED, r.ocrStatus());
        assertEquals("mock", prescription.getOcrProvider());
        assertEquals(VerificationStatus.UNVERIFIED, r.verificationStatus(), "OCR never verifies anything");
        List<PrescriptionItem> items = prescription.getItems();
        assertEquals(3, items.size());
        assertTrue(items.stream().allMatch(i -> i.getSource() == ItemSource.OCR && !i.isReviewed()));
        assertEquals(List.of(false, false, true), items.stream().map(PrescriptionItem::isConfidenceFlagged).toList());
        assertEquals(1, r.pendingReviewCount());
        assertEquals("Paracetamol", items.get(0).getGenericName());
        assertEquals("Azithromycin", items.get(2).getGenericName(), "OCR '5OO' still resolves");
        assertEquals(new BigDecimal("58.00"), items.get(2).getConfidence());
        assertTrue(items.get(2).getExtractedText().contains("medicine=Azithral 5OO"));
        assertEquals(new BigDecimal("81.67"), prescription.getOcrConfidence());
        assertNotNull(prescription.getOcrRawText());
    }

    @Test
    void providerFailure_marksFailedWithSafeMessageAndNoItems() {
        OcrProvider failing = mock(OcrProvider.class);
        when(failing.name()).thenReturn("gemini:test");
        when(failing.extract(any(), any())).thenThrow(new OcrException("Gemini OCR service is unreachable"));

        PrescriptionResponse r = service(failing).runOcr(7L, DOCTOR_USER, Role.DOCTOR);

        assertEquals(OcrStatus.FAILED, r.ocrStatus());
        assertEquals("Gemini OCR service is unreachable", r.ocrError());
        assertTrue(prescription.getItems().isEmpty());
    }

    @Test
    void unexpectedError_marksFailedWithGenericMessage() {
        OcrProvider broken = mock(OcrProvider.class);
        when(broken.name()).thenReturn("x");
        when(broken.extract(any(), any())).thenThrow(new IllegalStateException("secret internals"));

        PrescriptionResponse r = service(broken).runOcr(7L, DOCTOR_USER, Role.DOCTOR);

        assertEquals(OcrStatus.FAILED, r.ocrStatus());
        assertEquals("OCR failed unexpectedly", r.ocrError());
    }

    @Test
    void failedOcr_canBeRetried() {
        prescription.setOcrStatus(OcrStatus.FAILED);
        assertEquals(OcrStatus.COMPLETED, service(new MockOcrProvider()).runOcr(7L, DOCTOR_USER, Role.DOCTOR).ocrStatus());
    }

    @Test
    void completedOcr_isNeverOverwritten() {
        prescription.setOcrStatus(OcrStatus.COMPLETED);
        OcrProvider provider = mock(OcrProvider.class);

        assertThrows(CuraException.class, () -> service(provider).runOcr(7L, DOCTOR_USER, Role.DOCTOR));
        verify(provider, never()).extract(any(), any());
    }

    @Test
    void runningOcr_returnsConflict() {
        prescription.setOcrStatus(OcrStatus.PROCESSING);
        assertThrows(ConflictException.class,
                () -> service(new MockOcrProvider()).runOcr(7L, DOCTOR_USER, Role.DOCTOR));
    }

    @Test
    void noImage_isRejected() {
        Prescription noImage = new Prescription();
        noImage.setId(8L);
        when(prescriptionService.requireEditable(8L, DOCTOR_USER, Role.DOCTOR)).thenReturn(noImage);

        assertThrows(CuraException.class, () -> service(new MockOcrProvider()).runOcr(8L, DOCTOR_USER, Role.DOCTOR));
    }

    @Test
    void nonAuthor_isDeniedBeforeAnyProviderCall() {
        when(prescriptionService.requireEditable(7L, OTHER_DOCTOR_USER, Role.DOCTOR))
                .thenThrow(new AccessDeniedException());
        OcrProvider provider = mock(OcrProvider.class);

        assertThrows(AccessDeniedException.class, () -> service(provider).runOcr(7L, OTHER_DOCTOR_USER, Role.DOCTOR));
        verify(provider, never()).extract(any(), any());
    }
}
