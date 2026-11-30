package com.cura.emr.service;

import com.cura.common.exception.AccessDeniedException;
import com.cura.common.exception.CuraException;
import com.cura.common.storage.FileStorageService;
import com.cura.doctor.entity.Doctor;
import com.cura.emr.dto.AttachmentDownload;
import com.cura.emr.dto.AttachmentResponse;
import com.cura.emr.entity.AttachmentType;
import com.cura.emr.entity.MedicalRecord;
import com.cura.emr.entity.RecordAttachment;
import com.cura.emr.repository.RecordAttachmentRepository;
import com.cura.user.entity.Role;
import com.cura.user.entity.User;
import com.cura.user.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.mock.web.MockMultipartFile;

import java.io.InputStream;
import java.util.Optional;

import static com.cura.emr.EmrFixtures.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class AttachmentServiceTest {

    static final byte[] PDF = "%PDF-1.4\n% synthetic\n".getBytes();
    static final byte[] PNG = {(byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A, 0, 0};
    static final byte[] JPEG = {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0, 0, 0};
    static final byte[] EXE = {'M', 'Z', (byte) 0x90, 0, 3, 0, 0, 0};

    @Mock private RecordAttachmentRepository attachmentRepository;
    @Mock private MedicalRecordService recordService;
    @Mock private RecordAccessPolicy policy;
    @Mock private UserRepository userRepository;
    @Mock private FileStorageService storage;

    private AttachmentService service;
    private User patientA;
    private MedicalRecord record;

    @BeforeEach
    void setUp() {
        service = new AttachmentService(attachmentRepository, recordService, policy, userRepository, storage);
        patientA = user(PATIENT_A, Role.PATIENT, "Asha");
        Doctor author = doctor(5L, DOCTOR_USER);
        record = record(1L, patientA, author, false);
    }

    private void allowUploadByPatient() {
        when(recordService.requireReadable(1L, PATIENT_A, Role.PATIENT)).thenReturn(record);
        when(policy.canUpload(record, PATIENT_A, Role.PATIENT)).thenReturn(true);
        when(userRepository.findById(PATIENT_A)).thenReturn(Optional.of(patientA));
    }

    // ── upload ────────────────────────────────────────────────────────────

    @Test
    void upload_validPdf_storesUnderGeneratedKeyAndKeepsOriginalName() {
        allowUploadByPatient();
        when(storage.store(any(InputStream.class), eq("records/1"), eq("pdf"))).thenReturn("records/1/abc-uuid.pdf");
        when(attachmentRepository.saveAndFlush(any(RecordAttachment.class))).thenAnswer(inv -> {
            RecordAttachment a = inv.getArgument(0);
            a.setId(50L);
            return a;
        });

        AttachmentResponse r = service.upload(1L, PATIENT_A, Role.PATIENT,
                new MockMultipartFile("file", "C:\\fakepath\\blood report.pdf", "application/pdf", PDF),
                AttachmentType.LAB_REPORT);

        ArgumentCaptor<RecordAttachment> saved = ArgumentCaptor.forClass(RecordAttachment.class);
        verify(attachmentRepository).saveAndFlush(saved.capture());
        assertEquals("blood report.pdf", saved.getValue().getOriginalFilename());
        assertEquals("abc-uuid.pdf", saved.getValue().getStoredFilename());
        assertEquals("records/1/abc-uuid.pdf", saved.getValue().getFilePath());
        assertEquals(50L, r.id());
        assertEquals(AttachmentType.LAB_REPORT, r.attachmentType());
        assertEquals(PDF.length, r.fileSizeBytes());
    }

    @Test
    void upload_byUserWhoCannotUpload_isDeniedAndNothingStored() {
        when(recordService.requireReadable(1L, OTHER_DOCTOR_USER, Role.DOCTOR)).thenReturn(record);
        when(policy.canUpload(record, OTHER_DOCTOR_USER, Role.DOCTOR)).thenReturn(false);

        assertThrows(AccessDeniedException.class, () -> service.upload(1L, OTHER_DOCTOR_USER, Role.DOCTOR,
                new MockMultipartFile("file", "x.pdf", "application/pdf", PDF), AttachmentType.OTHER));
        verifyNoInteractions(storage);
    }

    @Test
    void upload_byPatientWhoCannotReadRecord_isDenied() {
        when(recordService.requireReadable(1L, PATIENT_B, Role.PATIENT)).thenThrow(new AccessDeniedException());

        assertThrows(AccessDeniedException.class, () -> service.upload(1L, PATIENT_B, Role.PATIENT,
                new MockMultipartFile("file", "x.pdf", "application/pdf", PDF), AttachmentType.OTHER));
        verifyNoInteractions(storage);
    }

    @Test
    void upload_dbFailure_deletesStoredFile() {
        allowUploadByPatient();
        when(storage.store(any(InputStream.class), any(), any())).thenReturn("records/1/k.pdf");
        when(attachmentRepository.saveAndFlush(any())).thenThrow(new DataIntegrityViolationException("boom"));

        assertThrows(DataIntegrityViolationException.class, () -> service.upload(1L, PATIENT_A, Role.PATIENT,
                new MockMultipartFile("file", "x.pdf", "application/pdf", PDF), AttachmentType.OTHER));
        verify(storage).delete("records/1/k.pdf");
    }

    @Test
    void upload_executableRenamedToPdf_isRejected() {
        when(recordService.requireReadable(1L, PATIENT_A, Role.PATIENT)).thenReturn(record);
        when(policy.canUpload(record, PATIENT_A, Role.PATIENT)).thenReturn(true);

        assertThrows(CuraException.class, () -> service.upload(1L, PATIENT_A, Role.PATIENT,
                new MockMultipartFile("file", "report.pdf", "application/pdf", EXE), AttachmentType.OTHER));
        verifyNoInteractions(storage);
    }

    // ── validation helpers ───────────────────────────────────────────────

    @Test
    void validate_detectsAllowedTypesBySignature() {
        assertEquals("application/pdf", AttachmentService.validate(new MockMultipartFile("f", "a.pdf", "application/pdf", PDF)));
        assertEquals("image/png", AttachmentService.validate(new MockMultipartFile("f", "a.png", "image/png", PNG)));
        assertEquals("image/jpeg", AttachmentService.validate(new MockMultipartFile("f", "a.jpg", "image/jpeg", JPEG)));
        assertEquals("image/jpeg", AttachmentService.validate(new MockMultipartFile("f", "a.jpg", "image/jpg", JPEG)));
    }

    @Test
    void validate_rejectsEmptyMismatchedAndUnknownFiles() {
        assertThrows(CuraException.class,
                () -> AttachmentService.validate(new MockMultipartFile("f", "a.pdf", "application/pdf", new byte[0])));
        assertThrows(CuraException.class,
                () -> AttachmentService.validate(new MockMultipartFile("f", "a.png", "image/png", PDF)));
        assertThrows(CuraException.class,
                () -> AttachmentService.validate(new MockMultipartFile("f", "a.txt", "text/plain", "hello".getBytes())));
    }

    @Test
    void validate_rejectsFilesOver10MB() {
        byte[] big = new byte[(int) AttachmentService.MAX_BYTES + 1];
        System.arraycopy(PDF, 0, big, 0, PDF.length);
        assertThrows(CuraException.class,
                () -> AttachmentService.validate(new MockMultipartFile("f", "a.pdf", "application/pdf", big)));
    }

    @Test
    void sanitizeFilename_stripsPathsAndControlCharacters() {
        assertEquals("passwd", AttachmentService.sanitizeFilename("../../etc/passwd"));
        assertEquals("scan.png", AttachmentService.sanitizeFilename("C:\\Users\\x\\scan.png"));
        assertEquals("ab.pdf", AttachmentService.sanitizeFilename("a\u0000b.pdf"));
        assertEquals("file", AttachmentService.sanitizeFilename(".."));
        assertEquals("file", AttachmentService.sanitizeFilename(null));
    }

    // ── download ──────────────────────────────────────────────────────────

    private RecordAttachment stored() {
        RecordAttachment a = new RecordAttachment();
        a.setId(50L);
        a.setRecord(record);
        a.setFilePath("records/1/k.pdf");
        a.setContentType("application/pdf");
        a.setOriginalFilename("blood report.pdf");
        a.setFileSizeBytes(PDF.length);
        a.setUploadedBy(patientA);
        return a;
    }

    @Test
    void download_allowedReader_getsFileAndMetadata() {
        when(attachmentRepository.findByIdWithRecord(50L)).thenReturn(Optional.of(stored()));
        when(policy.canRead(record, DOCTOR_USER, Role.DOCTOR)).thenReturn(true);
        when(storage.load("records/1/k.pdf")).thenReturn(new ByteArrayResource(PDF));

        AttachmentDownload d = service.download(50L, DOCTOR_USER, Role.DOCTOR);

        assertEquals("application/pdf", d.contentType());
        assertEquals("blood report.pdf", d.originalFilename());
        assertEquals(PDF.length, d.sizeBytes());
    }

    @Test
    void download_patientBDownloadingPatientAFile_isDenied() {
        when(attachmentRepository.findByIdWithRecord(50L)).thenReturn(Optional.of(stored()));
        when(policy.canRead(record, PATIENT_B, Role.PATIENT)).thenReturn(false);

        assertThrows(AccessDeniedException.class, () -> service.download(50L, PATIENT_B, Role.PATIENT));
        verifyNoInteractions(storage);
    }
}
