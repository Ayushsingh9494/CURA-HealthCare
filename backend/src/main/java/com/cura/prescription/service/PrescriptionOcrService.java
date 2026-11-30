package com.cura.prescription.service;

import com.cura.audit.Audited;
import com.cura.common.exception.ConflictException;
import com.cura.common.exception.CuraException;
import com.cura.common.storage.FileStorageService;
import com.cura.prescription.dto.PrescriptionResponse;
import com.cura.prescription.entity.ItemSource;
import com.cura.prescription.entity.OcrStatus;
import com.cura.prescription.entity.Prescription;
import com.cura.prescription.entity.PrescriptionItem;
import com.cura.prescription.ocr.OcrException;
import com.cura.prescription.ocr.OcrProvider;
import com.cura.prescription.ocr.OcrResult;
import com.cura.prescription.repository.PrescriptionRepository;
import com.cura.user.entity.Role;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.io.IOException;
import java.io.InputStream;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Instant;

/**
 * Runs OCR on a prescription's original image through the configured {@link OcrProvider}.
 *
 * <p>Three short transactions instead of one long one, so a slow AI call never holds a database lock:
 * <ol>
 *   <li>lock, check, mark {@code PROCESSING} (commit) — a concurrent second request gets 409;</li>
 *   <li>call the provider outside any transaction;</li>
 *   <li>lock again and store the result as {@code COMPLETED} items, or {@code FAILED} with a safe error message.</li>
 * </ol>
 * OCR may run when the status is NOT_REQUESTED or FAILED; a COMPLETED result is never overwritten — the doctor
 * corrects lines instead. Every extracted line below the confidence threshold is flagged for review.
 */
@Service
public class PrescriptionOcrService {

    private static final Logger log = LoggerFactory.getLogger(PrescriptionOcrService.class);

    private final PrescriptionRepository prescriptionRepository;
    private final PrescriptionService prescriptionService;
    private final FileStorageService storage;
    private final OcrProvider ocrProvider;
    private final GenericNameLookup genericNames;
    private final TransactionTemplate tx;
    private final Clock clock;
    private final double threshold;

    public PrescriptionOcrService(PrescriptionRepository prescriptionRepository,
                                  PrescriptionService prescriptionService,
                                  FileStorageService storage,
                                  OcrProvider ocrProvider,
                                  GenericNameLookup genericNames,
                                  PlatformTransactionManager transactionManager,
                                  Clock clock,
                                  @Value("${cura.ai.ocr.confidence-threshold:0.75}") double threshold) {
        this.prescriptionRepository = prescriptionRepository;
        this.prescriptionService = prescriptionService;
        this.storage = storage;
        this.ocrProvider = ocrProvider;
        this.genericNames = genericNames;
        this.tx = new TransactionTemplate(transactionManager);
        this.clock = clock;
        this.threshold = threshold;
    }

    /**
     * Reads the prescription image and stores the proposed lines (all unverified).
     *
     * @return the prescription after OCR; {@code ocrStatus} is COMPLETED or FAILED (a provider failure is
     *         reported in the body, not as an HTTP error, so the doctor can retry or enter lines manually)
     * @throws com.cura.common.exception.AccessDeniedException if the caller is not the record's authoring doctor
     * @throws ConflictException if OCR is already running (409)
     * @throws CuraException     if there is no image, OCR already completed, or the prescription is verified (422)
     */
    @Audited(action = "PRESCRIPTION_OCR", resourceType = PrescriptionService.RESOURCE, idArg = 0)
    public PrescriptionResponse runOcr(Long id, Long userId, Role role) {
        // 1. claim
        ImageRef ref = tx.execute(status -> {
            Prescription p = prescriptionService.requireEditable(id, userId, role);
            if (!p.hasImage()) {
                throw new CuraException("This prescription has no image to read");
            }
            switch (p.getOcrStatus()) {
                case PROCESSING -> throw new ConflictException("OCR is already running for this prescription");
                case COMPLETED -> throw new CuraException(
                        "OCR has already completed; correct the extracted lines instead of re-running it");
                default -> { }
            }
            p.setOcrStatus(OcrStatus.PROCESSING);
            p.setOcrError(null);
            p.setOcrProvider(ocrProvider.name());
            return new ImageRef(p.getOriginalImagePath(), p.getImageContentType());
        });

        // 2. extract (no transaction, no lock)
        OcrResult result = null;
        String error = null;
        try {
            byte[] bytes;
            try (InputStream in = storage.load(ref.key()).getInputStream()) {
                bytes = in.readAllBytes();
            }
            result = ocrProvider.extract(bytes, ref.contentType());
        } catch (OcrException e) {
            error = e.getMessage();
        } catch (IOException | RuntimeException e) {
            log.error("OCR failed unexpectedly for prescription {}: {}", id, e.getClass().getSimpleName());
            error = "OCR failed unexpectedly";
        }

        // 3. store
        final OcrResult finalResult = result;
        final String finalError = error;
        return tx.execute(status -> {
            Prescription p = prescriptionRepository.findByIdWithLock(id).orElseThrow();
            p.setOcrCompletedAt(Instant.now(clock));
            if (finalResult == null) {
                p.setOcrStatus(OcrStatus.FAILED);
                p.setOcrError(truncate(finalError, 500));
                log.warn("OCR failed for prescription {}", id);
            } else {
                store(p, finalResult);
                log.info("OCR completed for prescription {}: {} item(s)", id, finalResult.items().size());
            }
            return prescriptionService.toResponse(p, role);
        });
    }

    private void store(Prescription p, OcrResult result) {
        p.setOcrStatus(OcrStatus.COMPLETED);
        p.setOcrRawText(result.rawText());
        double sum = 0;
        for (OcrResult.ExtractedItem e : result.items()) {
            PrescriptionItem item = new PrescriptionItem();
            item.setSource(ItemSource.OCR);
            item.setMedicineName(truncate(e.medicineName(), 255));
            item.setDosage(truncate(e.dosage(), 100));
            item.setFrequency(truncate(e.frequency(), 100));
            item.setDuration(truncate(e.duration(), 100));
            item.setInstructions(e.instructions());
            item.setGenericName(genericNames.genericFor(e.medicineName()).orElse(null));
            item.setConfidence(percent(e.confidence()));
            item.setConfidenceFlagged(e.confidence() < threshold);
            item.setExtractedText(e.snapshot());
            p.addItem(item);
            sum += e.confidence();
        }
        p.setOcrConfidence(result.items().isEmpty() ? null : percent(sum / result.items().size()));
    }

    private static BigDecimal percent(double fraction) {
        return BigDecimal.valueOf(Math.max(0, Math.min(1, fraction)) * 100).setScale(2, RoundingMode.HALF_UP);
    }

    private static String truncate(String s, int max) {
        return s == null || s.length() <= max ? s : s.substring(0, max);
    }

    private record ImageRef(String key, String contentType) {
    }
}
