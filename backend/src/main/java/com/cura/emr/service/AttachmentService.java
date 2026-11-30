package com.cura.emr.service;

import com.cura.audit.Audited;
import com.cura.common.exception.AccessDeniedException;
import com.cura.common.exception.CuraException;
import com.cura.common.exception.ResourceNotFoundException;
import com.cura.common.storage.FileStorageService;
import com.cura.emr.dto.AttachmentDownload;
import com.cura.emr.dto.AttachmentResponse;
import com.cura.emr.entity.AttachmentType;
import com.cura.emr.entity.MedicalRecord;
import com.cura.emr.entity.RecordAttachment;
import com.cura.emr.repository.RecordAttachmentRepository;
import com.cura.user.entity.Role;
import com.cura.user.entity.User;
import com.cura.user.repository.UserRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.InputStream;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

/**
 * File attachments on medical records (lab reports, imaging, other documents).
 *
 * <p>Uploads are restricted to PDF, PNG and JPEG and are checked by their leading "magic" bytes,
 * not only by the client-supplied content type. Files are stored under a generated UUID name;
 * the original name is kept only as metadata.
 */
@Service
public class AttachmentService {

    private static final Logger log = LoggerFactory.getLogger(AttachmentService.class);
    static final String RESOURCE = "RECORD_ATTACHMENT";
    static final long MAX_BYTES = 10L * 1024 * 1024;

    /** Allowed content type -> stored file extension. */
    private static final Map<String, String> EXTENSIONS = Map.of(
            "application/pdf", "pdf",
            "image/png", "png",
            "image/jpeg", "jpg");

    private final RecordAttachmentRepository attachmentRepository;
    private final MedicalRecordService recordService;
    private final RecordAccessPolicy policy;
    private final UserRepository userRepository;
    private final FileStorageService storage;

    public AttachmentService(RecordAttachmentRepository attachmentRepository,
                             MedicalRecordService recordService,
                             RecordAccessPolicy policy,
                             UserRepository userRepository,
                             FileStorageService storage) {
        this.attachmentRepository = attachmentRepository;
        this.recordService = recordService;
        this.policy = policy;
        this.userRepository = userRepository;
        this.storage = storage;
    }

    /**
     * Stores a file and attaches it to a record. Allowed for the record's patient and its authoring doctor.
     *
     * @throws ResourceNotFoundException if the record does not exist
     * @throws AccessDeniedException     if the caller may not upload to it
     * @throws CuraException             if the file is empty, too large or not a PDF/PNG/JPEG (422)
     */
    @Transactional
    @Audited(action = "ATTACHMENT_UPLOAD", resourceType = RESOURCE)
    public AttachmentResponse upload(Long recordId, Long userId, Role role, MultipartFile file, AttachmentType type) {
        MedicalRecord record = recordService.requireReadable(recordId, userId, role);
        if (!policy.canUpload(record, userId, role)) {
            throw new AccessDeniedException("Only the patient or the authoring doctor can attach files to this record");
        }

        String contentType = validate(file);
        User uploader = userRepository.findById(userId)
                .orElseThrow(() -> new ResourceNotFoundException("User", userId));

        String key;
        try (InputStream in = file.getInputStream()) {
            key = storage.store(in, "records/" + recordId, EXTENSIONS.get(contentType));
        } catch (IOException e) {
            throw new CuraException("Could not read uploaded file", e);
        }

        try {
            RecordAttachment a = new RecordAttachment();
            a.setRecord(record);
            a.setOriginalFilename(sanitizeFilename(file.getOriginalFilename()));
            a.setStoredFilename(key.substring(key.lastIndexOf('/') + 1));
            a.setFilePath(key);
            a.setContentType(contentType);
            a.setFileSizeBytes(file.getSize());
            a.setAttachmentType(type != null ? type : AttachmentType.OTHER);
            a.setUploadedBy(uploader);
            RecordAttachment saved = attachmentRepository.saveAndFlush(a);
            log.info("Attachment {} stored for record {} ({} bytes)", saved.getId(), recordId, saved.getFileSizeBytes());
            return AttachmentResponse.from(saved);
        } catch (RuntimeException e) {
            storage.delete(key); // do not leave orphaned files behind
            throw e;
        }
    }

    /**
     * Lists a record's attachments for anyone who may read the record.
     *
     * @throws ResourceNotFoundException if the record does not exist
     * @throws AccessDeniedException     if the caller may not read it
     */
    @Transactional(readOnly = true)
    @Audited(action = "ATTACHMENT_LIST", resourceType = MedicalRecordService.RESOURCE, idArg = 0)
    public List<AttachmentResponse> list(Long recordId, Long userId, Role role) {
        recordService.requireReadable(recordId, userId, role);
        return attachmentRepository.findByRecordIdWithUploader(recordId).stream()
                .map(AttachmentResponse::from).toList();
    }

    /**
     * Opens an attachment for download if the caller may read its record.
     *
     * @throws ResourceNotFoundException if the attachment or its file does not exist
     * @throws AccessDeniedException     if the caller may not read the record
     */
    @Transactional(readOnly = true)
    @Audited(action = "ATTACHMENT_DOWNLOAD", resourceType = RESOURCE, idArg = 0)
    public AttachmentDownload download(Long attachmentId, Long userId, Role role) {
        RecordAttachment a = attachmentRepository.findByIdWithRecord(attachmentId)
                .orElseThrow(() -> new ResourceNotFoundException("Attachment", attachmentId));
        if (!policy.canRead(a.getRecord(), userId, role)) {
            throw new AccessDeniedException("You do not have access to this file");
        }
        return new AttachmentDownload(a.getId(), storage.load(a.getFilePath()), a.getContentType(),
                a.getOriginalFilename(), a.getFileSizeBytes());
    }

    // ── validation helpers ───────────────────────────────────────────────

    /** Returns the verified content type, or throws a 422 explaining why the file was rejected. */
    static String validate(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new CuraException("File is empty");
        }
        if (file.getSize() > MAX_BYTES) {
            throw new CuraException("File is larger than 10 MB");
        }
        byte[] head;
        try (InputStream in = file.getInputStream()) {
            head = in.readNBytes(8);
        } catch (IOException e) {
            throw new CuraException("Could not read uploaded file", e);
        }
        String detected = detectType(head);
        if (detected == null) {
            throw new CuraException("Only PDF, PNG and JPEG files are allowed");
        }
        String declared = file.getContentType();
        if (declared != null && !declared.equalsIgnoreCase(detected)
                && !(detected.equals("image/jpeg") && declared.equalsIgnoreCase("image/jpg"))) {
            throw new CuraException("File content does not match its declared type");
        }
        return detected;
    }

    /** Identifies PDF / PNG / JPEG from their signatures; null for anything else. */
    static String detectType(byte[] head) {
        if (startsWith(head, 0x25, 0x50, 0x44, 0x46, 0x2D)) {              // %PDF-
            return "application/pdf";
        }
        if (startsWith(head, 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)) { // \x89PNG\r\n\x1a\n
            return "image/png";
        }
        if (startsWith(head, 0xFF, 0xD8, 0xFF)) {                           // JPEG SOI
            return "image/jpeg";
        }
        return null;
    }

    private static boolean startsWith(byte[] data, int... sig) {
        if (data.length < sig.length) {
            return false;
        }
        for (int i = 0; i < sig.length; i++) {
            if ((data[i] & 0xFF) != sig[i]) {
                return false;
            }
        }
        return true;
    }

    /** Keeps only the last path segment, strips control characters and caps the length. */
    static String sanitizeFilename(String name) {
        if (name == null || name.isBlank()) {
            return "file";
        }
        String base = name.replace('\\', '/');
        base = base.substring(base.lastIndexOf('/') + 1);
        StringBuilder sb = new StringBuilder();
        base.codePoints().filter(cp -> !Character.isISOControl(cp)).forEach(sb::appendCodePoint);
        String cleaned = sb.toString().trim();
        if (cleaned.isEmpty() || Arrays.asList(".", "..").contains(cleaned)) {
            return "file";
        }
        return cleaned.length() > 255 ? cleaned.substring(cleaned.length() - 255) : cleaned;
    }
}
