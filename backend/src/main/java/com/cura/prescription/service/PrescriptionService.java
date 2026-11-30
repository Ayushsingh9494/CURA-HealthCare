package com.cura.prescription.service;

import com.cura.audit.Audited;
import com.cura.common.exception.AccessDeniedException;
import com.cura.common.exception.CuraException;
import com.cura.common.exception.ResourceNotFoundException;
import com.cura.common.storage.FileStorageService;
import com.cura.common.storage.UploadValidator;
import com.cura.emr.entity.MedicalRecord;
import com.cura.emr.service.MedicalRecordService;
import com.cura.emr.service.RecordAccessPolicy;
import com.cura.prescription.dto.ItemRequest;
import com.cura.prescription.dto.PrescriptionImage;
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
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.InputStream;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Objects;

/**
 * Prescriptions on medical records: creation (with an optional original image), reading, doctor corrections
 * and the explicit verification step.
 *
 * <p><strong>Safety rules</strong>
 * <ul>
 *   <li>The original image is stored once and never replaced (entity columns are not updatable; DB trigger).</li>
 *   <li>OCR output is a proposal. Nothing is final until the record's doctor calls {@link #verify}.</li>
 *   <li>VERIFIED requires every low-confidence line to have been reviewed; afterwards the prescription is locked.</li>
 *   <li>Corrections keep the original OCR snapshot and record who reviewed the line and when.</li>
 *   <li>Patients only see medicine lines once the prescription is VERIFIED.</li>
 * </ul>
 * Who may do what is delegated to {@link RecordAccessPolicy}: readers of the record may read its prescriptions;
 * only the record's authoring doctor may create, correct and verify.
 */
@Service
public class PrescriptionService {

    private static final Logger log = LoggerFactory.getLogger(PrescriptionService.class);
    static final String RESOURCE = "PRESCRIPTION";
    static final long MAX_IMAGE_BYTES = 10L * 1024 * 1024;

    private final PrescriptionRepository prescriptionRepository;
    private final PrescriptionItemRepository itemRepository;
    private final MedicalRecordService recordService;
    private final RecordAccessPolicy policy;
    private final UserRepository userRepository;
    private final FileStorageService storage;
    private final GenericNameLookup genericNames;
    private final Clock clock;

    public PrescriptionService(PrescriptionRepository prescriptionRepository,
                               PrescriptionItemRepository itemRepository,
                               MedicalRecordService recordService,
                               RecordAccessPolicy policy,
                               UserRepository userRepository,
                               FileStorageService storage,
                               GenericNameLookup genericNames,
                               Clock clock) {
        this.prescriptionRepository = prescriptionRepository;
        this.itemRepository = itemRepository;
        this.recordService = recordService;
        this.policy = policy;
        this.userRepository = userRepository;
        this.storage = storage;
        this.genericNames = genericNames;
        this.clock = clock;
    }

    /**
     * Creates a prescription on a record the calling doctor wrote, optionally storing the original image.
     *
     * @param image optional PDF/PNG/JPEG (≤ 10 MB) for OCR; stored once and never replaced
     * @throws ResourceNotFoundException if the record does not exist
     * @throws AccessDeniedException     if the caller is not the record's authoring doctor
     * @throws CuraException             if the image is invalid (422)
     */
    @Transactional
    @Audited(action = "PRESCRIPTION_CREATE", resourceType = RESOURCE)
    public PrescriptionResponse create(Long recordId, Long userId, Role role, String notes, MultipartFile image) {
        MedicalRecord record = recordService.requireReadable(recordId, userId, role);
        if (!policy.canEdit(record, userId, role)) {
            throw new AccessDeniedException("Only the doctor who wrote this record can add prescriptions to it");
        }
        User creator = userRepository.findById(userId)
                .orElseThrow(() -> new ResourceNotFoundException("User", userId));

        Prescription p = new Prescription();
        p.setRecord(record);
        p.setCreatedBy(creator);
        p.setNotes(trimToNull(notes));

        String storedKey = null;
        if (image != null && !image.isEmpty()) {
            String contentType = UploadValidator.validate(image, MAX_IMAGE_BYTES);
            try (InputStream in = image.getInputStream()) {
                storedKey = storage.store(in, "prescriptions/" + recordId, UploadValidator.extensionFor(contentType));
            } catch (IOException e) {
                throw new CuraException("Could not read uploaded image", e);
            }
            p.setOriginalImagePath(storedKey);
            p.setOriginalFilename(UploadValidator.sanitizeFilename(image.getOriginalFilename()));
            p.setImageContentType(contentType);
            p.setImageSizeBytes(image.getSize());
        }

        try {
            Prescription saved = prescriptionRepository.saveAndFlush(p);
            log.info("Prescription {} created on record {} (image: {})", saved.getId(), recordId, saved.hasImage());
            return PrescriptionResponse.from(saved, List.of(), false);
        } catch (RuntimeException e) {
            if (storedKey != null) {
                storage.delete(storedKey); // never leave an orphaned image behind
            }
            throw e;
        }
    }

    /**
     * Returns one prescription. Patients see medicine lines only once it is VERIFIED.
     *
     * @throws ResourceNotFoundException if it does not exist
     * @throws AccessDeniedException     if the caller may not read its record
     */
    @Transactional(readOnly = true)
    @Audited(action = "PRESCRIPTION_READ", resourceType = RESOURCE, idArg = 0)
    public PrescriptionResponse get(Long id, Long userId, Role role) {
        Prescription p = requireReadable(id, userId, role);
        return toResponse(p, role);
    }

    /**
     * Lists prescriptions.
     * <ul>
     *   <li>With {@code recordId}: that record's prescriptions, for anyone who may read the record.</li>
     *   <li>Without: a patient's own prescriptions, or those on records a doctor wrote.</li>
     * </ul>
     *
     * @throws AccessDeniedException if the caller may not read the record, or is an admin without {@code recordId}
     */
    @Transactional(readOnly = true)
    @Audited(action = "PRESCRIPTION_LIST", resourceType = "MEDICAL_RECORD", idArg = 0)
    public List<PrescriptionResponse> list(Long recordId, Long userId, Role role) {
        List<Prescription> found;
        if (recordId != null) {
            recordService.requireReadable(recordId, userId, role);
            found = prescriptionRepository.findByRecordIdWithDetails(recordId);
        } else {
            found = switch (role) {
                case PATIENT -> prescriptionRepository.findByPatientIdWithDetails(userId);
                case DOCTOR -> prescriptionRepository.findByDoctorUserIdWithDetails(userId);
                default -> throw new AccessDeniedException("Specify a recordId to list prescriptions");
            };
        }
        return found.stream().map(p -> toResponse(p, role)).toList();
    }

    /**
     * Opens the original prescription image for anyone who may read the record.
     *
     * @throws ResourceNotFoundException if the prescription or its image does not exist
     */
    @Transactional(readOnly = true)
    @Audited(action = "PRESCRIPTION_IMAGE_DOWNLOAD", resourceType = RESOURCE, idArg = 0)
    public PrescriptionImage image(Long id, Long userId, Role role) {
        Prescription p = requireReadable(id, userId, role);
        if (!p.hasImage()) {
            throw new ResourceNotFoundException("This prescription has no image");
        }
        return new PrescriptionImage(p.getId(), storage.load(p.getOriginalImagePath()), p.getImageContentType(),
                p.getOriginalFilename(), p.getImageSizeBytes() != null ? p.getImageSizeBytes() : -1);
    }

    /**
     * Adds a line typed by the doctor (e.g. something OCR missed). Manual lines count as reviewed.
     *
     * @throws CuraException if the prescription is already VERIFIED (422)
     */
    @Transactional
    @Audited(action = "PRESCRIPTION_ITEM_ADD", resourceType = RESOURCE, idArg = 0)
    public PrescriptionResponse addItem(Long id, Long userId, Role role, ItemRequest request) {
        Prescription p = requireEditable(id, userId, role);
        User doctor = userRepository.getReferenceById(userId);

        PrescriptionItem item = new PrescriptionItem();
        item.setSource(ItemSource.MANUAL);
        applyFields(item, request);
        item.setReviewed(true);
        item.setReviewedBy(doctor);
        item.setReviewedAt(Instant.now(clock));
        p.addItem(item);
        itemRepository.save(item);

        log.info("Manual item added to prescription {}", id);
        return toResponse(p, role);
    }

    /**
     * Corrects, confirms or excludes a line. The original OCR snapshot is kept; the line is marked reviewed
     * by the calling doctor.
     *
     * @throws ResourceNotFoundException if the item is not on this prescription
     * @throws CuraException             if the prescription is already VERIFIED (422)
     */
    @Transactional
    @Audited(action = "PRESCRIPTION_ITEM_UPDATE", resourceType = RESOURCE, idArg = 0)
    public PrescriptionResponse updateItem(Long id, Long itemId, Long userId, Role role, ItemRequest request) {
        Prescription p = requireEditable(id, userId, role);
        PrescriptionItem item = p.getItems().stream()
                .filter(i -> Objects.equals(i.getId(), itemId))
                .findFirst()
                .orElseThrow(() -> new ResourceNotFoundException("Prescription item", itemId));

        applyFields(item, request);
        item.setExcluded(request.excluded());
        item.setReviewed(true);
        item.setReviewedBy(userRepository.getReferenceById(userId));
        item.setReviewedAt(Instant.now(clock));

        log.info("Prescription {} item {} reviewed (excluded={})", id, itemId, request.excluded());
        return toResponse(p, role);
    }

    /**
     * Records the doctor's explicit decision on the prescription.
     * <ul>
     *   <li>{@code VERIFIED}: needs at least one included line and no unreviewed low-confidence line; locks it.</li>
     *   <li>{@code FLAGGED}: needs notes explaining the problem; the prescription stays editable.</li>
     * </ul>
     *
     * @throws CuraException if the decision is not allowed in the current state (422)
     */
    @Transactional
    @Audited(action = "PRESCRIPTION_VERIFY", resourceType = RESOURCE, idArg = 0)
    public PrescriptionResponse verify(Long id, Long userId, Role role, VerifyRequest request) {
        Prescription p = requireEditable(id, userId, role);
        if (p.getOcrStatus() == OcrStatus.PROCESSING) {
            throw new CuraException("OCR is still running for this prescription");
        }
        String notes = trimToNull(request.notes());

        switch (request.status()) {
            case VERIFIED -> {
                long included = p.getItems().stream().filter(i -> !i.isExcluded()).count();
                if (included == 0) {
                    throw new CuraException("Add or keep at least one medicine before verifying");
                }
                long unreviewed = p.getItems().stream()
                        .filter(i -> i.isConfidenceFlagged() && !i.isReviewed()).count();
                if (unreviewed > 0) {
                    throw new CuraException("Review " + unreviewed + " low-confidence item"
                            + (unreviewed == 1 ? "" : "s") + " before verifying");
                }
            }
            case FLAGGED -> {
                if (notes == null) {
                    throw new CuraException("Explain why the prescription is flagged");
                }
            }
            default -> throw new CuraException("Status must be VERIFIED or FLAGGED");
        }

        p.setVerificationStatus(request.status());
        p.setVerifiedBy(userRepository.getReferenceById(userId));
        p.setVerifiedAt(Instant.now(clock));
        p.setVerificationNotes(notes);
        log.info("Prescription {} marked {}", id, request.status());
        return toResponse(p, role);
    }

    // ── helpers shared with PrescriptionOcrService ───────────────────────

    /** Loads a prescription and checks the caller may read its record. */
    Prescription requireReadable(Long id, Long userId, Role role) {
        Prescription p = prescriptionRepository.findByIdWithDetails(id)
                .orElseThrow(() -> new ResourceNotFoundException("Prescription", id));
        if (!policy.canRead(p.getRecord(), userId, role)) {
            throw new AccessDeniedException("You do not have access to this prescription");
        }
        return p;
    }

    /**
     * Locks a prescription for changes and checks the caller is the record's authoring doctor
     * and that it is not VERIFIED (verified prescriptions are locked).
     */
    Prescription requireEditable(Long id, Long userId, Role role) {
        Prescription p = prescriptionRepository.findByIdWithLock(id)
                .orElseThrow(() -> new ResourceNotFoundException("Prescription", id));
        if (!policy.canEdit(p.getRecord(), userId, role)) {
            throw new AccessDeniedException("Only the doctor who wrote the record can change this prescription");
        }
        if (p.getVerificationStatus() == VerificationStatus.VERIFIED) {
            throw new CuraException("This prescription is verified and can no longer be changed");
        }
        return p;
    }

    /**
     * Builds the response for the caller. Patients see nothing until the prescription is VERIFIED, and then only
     * the included lines — excluded (rejected) lines are review history for clinicians, not medication to take.
     */
    PrescriptionResponse toResponse(Prescription p, Role role) {
        boolean patient = role == Role.PATIENT;
        boolean hide = patient && p.getVerificationStatus() != VerificationStatus.VERIFIED;
        List<PrescriptionItem> items = itemRepository.findByPrescriptionId(p.getId());
        if (patient) {
            items = items.stream().filter(i -> !i.isExcluded()).toList();
        }
        return PrescriptionResponse.from(p, items, hide);
    }

    /** Copies editable fields and refreshes the generic name from the (possibly corrected) medicine name. */
    void applyFields(PrescriptionItem item, ItemRequest r) {
        item.setMedicineName(r.medicineName().trim());
        item.setDosage(trimToNull(r.dosage()));
        item.setFrequency(trimToNull(r.frequency()));
        item.setDuration(trimToNull(r.duration()));
        item.setInstructions(trimToNull(r.instructions()));
        item.setGenericName(genericNames.genericFor(item.getMedicineName()).orElse(null));
    }

    static String trimToNull(String s) {
        if (s == null) {
            return null;
        }
        String t = s.trim();
        return t.isEmpty() ? null : t;
    }
}
