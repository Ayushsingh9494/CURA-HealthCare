package com.cura.medication.service;

import com.cura.common.exception.AccessDeniedException;
import com.cura.common.exception.CuraException;
import com.cura.common.exception.ResourceNotFoundException;
import com.cura.doctor.entity.Doctor;
import com.cura.emr.entity.MedicalRecord;
import com.cura.medication.dto.ReminderRequest;
import com.cura.medication.dto.ReminderResponse;
import com.cura.medication.entity.MedicationReminder;
import com.cura.medication.repository.MedicationReminderRepository;
import com.cura.medication.repository.ReminderDeliveryRepository;
import com.cura.prescription.entity.Prescription;
import com.cura.prescription.entity.PrescriptionItem;
import com.cura.prescription.entity.VerificationStatus;
import com.cura.prescription.repository.PrescriptionItemRepository;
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

import java.time.Clock;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import static com.cura.emr.EmrFixtures.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class ReminderServiceTest {

    /** 2026-12-01 23:00 UTC = 2026-12-02 04:30 in Asia/Kolkata (a Wednesday there). */
    static final Instant NOW = Instant.parse("2026-12-01T23:00:00Z");

    @Mock private MedicationReminderRepository reminderRepository;
    @Mock private ReminderDeliveryRepository deliveryRepository;
    @Mock private PrescriptionItemRepository itemRepository;
    @Mock private UserRepository userRepository;

    private ReminderService service;
    private User patientA;
    private PrescriptionItem item;
    private Prescription prescription;

    @BeforeEach
    void setUp() {
        service = new ReminderService(reminderRepository, deliveryRepository, itemRepository, userRepository,
                Clock.fixed(NOW, ZoneOffset.UTC));
        patientA = user(PATIENT_A, Role.PATIENT, "Asha");
        when(userRepository.findById(PATIENT_A)).thenReturn(Optional.of(patientA));
        when(reminderRepository.save(any(MedicationReminder.class))).thenAnswer(inv -> {
            MedicationReminder r = inv.getArgument(0);
            r.setId(70L);
            return r;
        });
        when(deliveryRepository.findFirstByReminderIdAndSentAtIsNotNullOrderBySentAtDesc(any())).thenReturn(Optional.empty());

        Doctor author = doctor(5L, DOCTOR_USER);
        MedicalRecord record = record(1L, patientA, author, false);
        prescription = new Prescription();
        prescription.setId(7L);
        prescription.setRecord(record);
        prescription.setVerificationStatus(VerificationStatus.VERIFIED);
        item = new PrescriptionItem();
        item.setId(30L);
        item.setMedicineName("Pan 40");
        item.setDosage("40 mg");
        prescription.addItem(item);
        when(itemRepository.findById(30L)).thenReturn(Optional.of(item));
    }

    private static ReminderRequest standalone(String name) {
        return new ReminderRequest(null, name, " 1 tablet ", " After food ", LocalTime.parse("08:00:30"),
                null, null, null, null, null);
    }

    private static ReminderRequest fromItem(Long itemId) {
        return new ReminderRequest(itemId, "ignored", "ignored", null, LocalTime.parse("21:00"),
                Set.of(DayOfWeek.MONDAY), "Asia/Kolkata", LocalDate.parse("2026-12-02"), LocalDate.parse("2026-12-06"), null);
    }

    // ── create ────────────────────────────────────────────────────────────

    @Test
    void createStandalone_appliesDefaultsAndTrims() {
        ReminderResponse r = service.create(PATIENT_A, standalone("  Vitamin D  "));

        assertEquals("Vitamin D", r.medicineName());
        assertEquals("1 tablet", r.dosage());
        assertEquals("After food", r.instructions());
        assertEquals(LocalTime.of(8, 0), r.reminderTime(), "seconds are dropped");
        assertEquals("Asia/Kolkata", r.timezone());
        assertEquals(LocalDate.parse("2026-12-02"), r.startDate(), "today in the reminder's zone, not in UTC");
        assertTrue(r.daysOfWeek().isEmpty(), "empty = every day");
        assertTrue(r.active());
        assertEquals(Instant.parse("2026-12-02T02:30:00Z"), r.nextDueAt());
        assertNull(r.prescriptionItemId());
    }

    @Test
    void createStandalone_withoutName_isRejected() {
        assertThrows(CuraException.class, () -> service.create(PATIENT_A, standalone("  ")));
        verify(reminderRepository, never()).save(any());
    }

    @Test
    void createFromVerifiedItem_copiesNameAndDosageFromPrescription() {
        ReminderResponse r = service.create(PATIENT_A, fromItem(30L));

        ArgumentCaptor<MedicationReminder> saved = ArgumentCaptor.forClass(MedicationReminder.class);
        verify(reminderRepository).save(saved.capture());
        assertEquals("Pan 40", r.medicineName());
        assertEquals("40 mg", r.dosage());
        assertSame(item, saved.getValue().getPrescriptionItem());
        assertEquals(30L, r.prescriptionItemId());
        assertEquals(7L, r.prescriptionId());
        assertEquals(List.of(DayOfWeek.MONDAY), r.daysOfWeek());
        assertNull(r.nextDueAt(), "range Dec 2-6 has no Monday");
    }

    @Test
    void createFromUnverifiedOrFlaggedPrescription_isRejected() {
        for (VerificationStatus s : List.of(VerificationStatus.UNVERIFIED, VerificationStatus.FLAGGED)) {
            prescription.setVerificationStatus(s);
            assertThrows(CuraException.class, () -> service.create(PATIENT_A, fromItem(30L)), s.name());
        }
        verify(reminderRepository, never()).save(any());
    }

    @Test
    void createFromExcludedItem_isRejected() {
        item.setExcluded(true);
        assertThrows(CuraException.class, () -> service.create(PATIENT_A, fromItem(30L)));
    }

    @Test
    void createFromAnotherPatientsPrescription_isDenied() {
        when(userRepository.findById(PATIENT_B)).thenReturn(Optional.of(user(PATIENT_B, Role.PATIENT, "Bala")));
        assertThrows(AccessDeniedException.class, () -> service.create(PATIENT_B, fromItem(30L)));
    }

    @Test
    void createFromMissingItem_isNotFound() {
        when(itemRepository.findById(99L)).thenReturn(Optional.empty());
        assertThrows(ResourceNotFoundException.class, () -> service.create(PATIENT_A, fromItem(99L)));
    }

    @Test
    void invalidZoneOrReversedDates_areRejected() {
        assertThrows(CuraException.class, () -> service.create(PATIENT_A, new ReminderRequest(null, "X", null, null,
                LocalTime.NOON, null, "Mars/Olympus", null, null, null)));
        assertThrows(CuraException.class, () -> service.create(PATIENT_A, new ReminderRequest(null, "X", null, null,
                LocalTime.NOON, null, null, LocalDate.parse("2026-12-10"), LocalDate.parse("2026-12-09"), null)));
    }

    // ── update / deactivate ───────────────────────────────────────────────

    private MedicationReminder existing(boolean linked) {
        MedicationReminder r = new MedicationReminder();
        r.setId(70L);
        r.setPatient(patientA);
        r.setMedicineName(linked ? "Pan 40" : "Vitamin D");
        r.setReminderTime(LocalTime.of(8, 0));
        r.setStartDate(LocalDate.parse("2026-12-01"));
        if (linked) {
            r.setPrescriptionItem(item);
        }
        when(reminderRepository.findById(70L)).thenReturn(Optional.of(r));
        return r;
    }

    @Test
    void updateLinkedReminder_keepsPrescribedNameButChangesSchedule() {
        MedicationReminder r = existing(true);
        service.update(70L, PATIENT_A, new ReminderRequest(null, "Something else", null, null, LocalTime.of(9, 30),
                null, null, null, null, false));

        assertEquals("Pan 40", r.getMedicineName());
        assertEquals(LocalTime.of(9, 30), r.getReminderTime());
        assertFalse(r.isActive());
        assertEquals(LocalDate.parse("2026-12-01"), r.getStartDate(), "start date kept when not sent");
    }

    @Test
    void updateStandaloneReminder_changesName() {
        MedicationReminder r = existing(false);
        service.update(70L, PATIENT_A, standalone("Vitamin B12"));
        assertEquals("Vitamin B12", r.getMedicineName());
        assertTrue(r.isActive(), "null active keeps the current value");
    }

    @Test
    void anotherPatientsReminder_cannotBeChangedOrDeactivated() {
        existing(false);
        assertThrows(AccessDeniedException.class, () -> service.update(70L, PATIENT_B, standalone("X")));
        assertThrows(AccessDeniedException.class, () -> service.deactivate(70L, PATIENT_B));
    }

    @Test
    void deactivate_stopsFutureFiring() {
        MedicationReminder r = existing(false);
        ReminderResponse resp = service.deactivate(70L, PATIENT_A);
        assertFalse(r.isActive());
        assertNull(resp.nextDueAt());
    }

    // ── nextDue ───────────────────────────────────────────────────────────

    @Test
    void nextDue_skipsToNextSelectedWeekdayAndStopsAfterEndDate() {
        MedicationReminder r = new MedicationReminder();
        r.setReminderTime(LocalTime.of(8, 0));
        r.setStartDate(LocalDate.parse("2026-12-01"));
        r.setDaysOfWeek(Set.of(DayOfWeek.FRIDAY));
        // From Wed 2026-12-02 04:30 IST the next Friday 08:00 IST is 2026-12-04 02:30Z
        assertEquals(Instant.parse("2026-12-04T02:30:00Z"), ReminderService.nextDue(r, NOW));
        r.setEndDate(LocalDate.parse("2026-12-03"));
        assertNull(ReminderService.nextDue(r, NOW));
    }
}
