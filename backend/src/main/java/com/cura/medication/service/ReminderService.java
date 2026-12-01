package com.cura.medication.service;

import com.cura.audit.Audited;
import com.cura.common.exception.AccessDeniedException;
import com.cura.common.exception.CuraException;
import com.cura.common.exception.ResourceNotFoundException;
import com.cura.medication.dto.ReminderRequest;
import com.cura.medication.dto.ReminderResponse;
import com.cura.medication.entity.MedicationReminder;
import com.cura.medication.entity.ReminderDelivery;
import com.cura.medication.repository.MedicationReminderRepository;
import com.cura.medication.repository.ReminderDeliveryRepository;
import com.cura.prescription.entity.PrescriptionItem;
import com.cura.prescription.entity.VerificationStatus;
import com.cura.prescription.repository.PrescriptionItemRepository;
import com.cura.user.entity.User;
import com.cura.user.repository.UserRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.DateTimeException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Objects;

/**
 * Patients' medication reminders: create (standalone or from a verified prescription line), list, update and
 * deactivate. Only the owning patient can see or change a reminder. Delivery is done by
 * {@link ReminderDispatchService}.
 */
@Service
public class ReminderService {

    private static final Logger log = LoggerFactory.getLogger(ReminderService.class);
    static final String RESOURCE = "MEDICATION_REMINDER";
    static final String DEFAULT_ZONE = "Asia/Kolkata";
    /** How far ahead {@link #nextDue} looks (one week covers every weekday pattern). */
    private static final int LOOKAHEAD_DAYS = 8;

    private final MedicationReminderRepository reminderRepository;
    private final ReminderDeliveryRepository deliveryRepository;
    private final PrescriptionItemRepository itemRepository;
    private final UserRepository userRepository;
    private final Clock clock;

    public ReminderService(MedicationReminderRepository reminderRepository,
                           ReminderDeliveryRepository deliveryRepository,
                           PrescriptionItemRepository itemRepository,
                           UserRepository userRepository,
                           Clock clock) {
        this.reminderRepository = reminderRepository;
        this.deliveryRepository = deliveryRepository;
        this.itemRepository = itemRepository;
        this.userRepository = userRepository;
        this.clock = clock;
    }

    /** The patient's reminders (active first) with their next due time. */
    @Transactional(readOnly = true)
    @Audited(action = "REMINDER_LIST", resourceType = RESOURCE)
    public List<ReminderResponse> list(Long patientId) {
        return reminderRepository.findByPatientId(patientId).stream().map(this::toResponse).toList();
    }

    /**
     * Creates a reminder. When {@code prescriptionItemId} is given, the line must belong to the patient, be on a
     * VERIFIED prescription and not be excluded; the medicine name and dosage are copied from it.
     *
     * @throws ResourceNotFoundException if the prescription line does not exist
     * @throws AccessDeniedException     if the line belongs to another patient
     * @throws CuraException             if the line is not verified/included, or the schedule is invalid (422)
     */
    @Transactional
    @Audited(action = "REMINDER_CREATE", resourceType = RESOURCE)
    public ReminderResponse create(Long patientId, ReminderRequest request) {
        User patient = userRepository.findById(patientId)
                .orElseThrow(() -> new ResourceNotFoundException("User", patientId));
        MedicationReminder r = new MedicationReminder();
        r.setPatient(patient);

        String name = trimToNull(request.medicineName());
        String dosage = trimToNull(request.dosage());
        if (request.prescriptionItemId() != null) {
            PrescriptionItem item = itemRepository.findById(request.prescriptionItemId())
                    .orElseThrow(() -> new ResourceNotFoundException("Prescription item", request.prescriptionItemId()));
            var prescription = item.getPrescription();
            if (!Objects.equals(prescription.getRecord().getPatient().getId(), patientId)) {
                throw new AccessDeniedException("This prescription belongs to another patient");
            }
            if (prescription.getVerificationStatus() != VerificationStatus.VERIFIED) {
                throw new CuraException("Reminders can only be created from a verified prescription");
            }
            if (item.isExcluded()) {
                throw new CuraException("This line was excluded by the doctor");
            }
            r.setPrescriptionItem(item);
            name = item.getMedicineName();
            dosage = item.getDosage();
        }
        if (name == null) {
            throw new CuraException("medicineName is required for a standalone reminder");
        }
        r.setMedicineName(name);
        r.setDosage(dosage);
        applySchedule(r, request, true);

        MedicationReminder saved = reminderRepository.save(r);
        log.info("Reminder {} created for patient {} (linked item: {})", saved.getId(), patientId,
                saved.getPrescriptionItem() != null);
        return toResponse(saved);
    }

    /**
     * Updates schedule and text of the patient's own reminder. For reminders linked to a prescription line,
     * the medicine name and dosage stay as prescribed.
     *
     * @throws ResourceNotFoundException if it does not exist
     * @throws AccessDeniedException     if it belongs to another patient
     */
    @Transactional
    @Audited(action = "REMINDER_UPDATE", resourceType = RESOURCE, idArg = 0)
    public ReminderResponse update(Long id, Long patientId, ReminderRequest request) {
        MedicationReminder r = requireOwned(id, patientId);
        if (r.getPrescriptionItem() == null) {
            String name = trimToNull(request.medicineName());
            if (name == null) {
                throw new CuraException("medicineName is required for a standalone reminder");
            }
            r.setMedicineName(name);
            r.setDosage(trimToNull(request.dosage()));
        }
        applySchedule(r, request, false);
        if (request.active() != null) {
            r.setActive(request.active());
        }
        return toResponse(r);
    }

    /**
     * Deactivates the patient's own reminder (kept for history; it no longer fires).
     *
     * @throws ResourceNotFoundException if it does not exist
     * @throws AccessDeniedException     if it belongs to another patient
     */
    @Transactional
    @Audited(action = "REMINDER_DEACTIVATE", resourceType = RESOURCE, idArg = 0)
    public ReminderResponse deactivate(Long id, Long patientId) {
        MedicationReminder r = requireOwned(id, patientId);
        r.setActive(false);
        log.info("Reminder {} deactivated", id);
        return toResponse(r);
    }

    /**
     * Next time the reminder fires strictly after {@code from}, or null if it never will
     * (inactive, ended, or no matching weekday within its range).
     */
    public static Instant nextDue(MedicationReminder r, Instant from) {
        if (!r.isActive()) {
            return null;
        }
        LocalDate day = LocalDate.ofInstant(from, r.zone());
        for (int i = 0; i <= LOOKAHEAD_DAYS; i++, day = day.plusDays(1)) {
            if (r.firesOn(day)) {
                Instant at = r.occurrenceOn(day);
                if (at.isAfter(from)) {
                    return at;
                }
            }
        }
        return null;
    }

    // ── helpers ───────────────────────────────────────────────────────────

    private MedicationReminder requireOwned(Long id, Long patientId) {
        MedicationReminder r = reminderRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Reminder", id));
        if (!Objects.equals(r.getPatient().getId(), patientId)) {
            throw new AccessDeniedException("This reminder belongs to another patient");
        }
        return r;
    }

    private void applySchedule(MedicationReminder r, ReminderRequest req, boolean creating) {
        String zone = trimToNull(req.timezone());
        if (zone == null) {
            zone = creating ? DEFAULT_ZONE : r.getTimezone();
        }
        try {
            ZoneId.of(zone);
        } catch (DateTimeException e) {
            throw new CuraException("Unknown time zone: " + zone);
        }
        LocalDate start = req.startDate() != null ? req.startDate()
                : creating ? LocalDate.now(clock.withZone(ZoneId.of(zone))) : r.getStartDate();
        if (req.endDate() != null && req.endDate().isBefore(start)) {
            throw new CuraException("endDate must be on or after startDate");
        }
        r.setTimezone(zone);
        r.setReminderTime(req.reminderTime().withSecond(0).withNano(0));
        r.setDaysOfWeek(req.daysOfWeek());
        r.setStartDate(start);
        r.setEndDate(req.endDate());
        r.setInstructions(trimToNull(req.instructions()));
    }

    private ReminderResponse toResponse(MedicationReminder r) {
        Instant last = r.getId() == null ? null : deliveryRepository
                .findFirstByReminderIdAndSentAtIsNotNullOrderBySentAtDesc(r.getId())
                .map(ReminderDelivery::getSentAt).orElse(null);
        return ReminderResponse.from(r, nextDue(r, Instant.now(clock)), last);
    }

    private static String trimToNull(String s) {
        if (s == null) {
            return null;
        }
        String t = s.trim();
        return t.isEmpty() ? null : t;
    }
}
