package com.cura.medication.service;

import com.cura.medication.entity.DeliveryStatus;
import com.cura.medication.entity.MedicationReminder;
import com.cura.medication.entity.ReminderDelivery;
import com.cura.medication.repository.MedicationReminderRepository;
import com.cura.medication.repository.ReminderDeliveryRepository;
import com.cura.notification.entity.NotificationType;
import com.cura.notification.provider.NotificationException;
import com.cura.notification.provider.NotificationMessage;
import com.cura.notification.provider.NotificationProvider;
import com.cura.user.entity.Role;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.transaction.PlatformTransactionManager;

import java.time.Clock;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneOffset;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static com.cura.emr.EmrFixtures.PATIENT_A;
import static com.cura.emr.EmrFixtures.user;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/** Scheduler logic with a fixed clock: what is due, exactly-once delivery, failures. */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class ReminderDispatchServiceTest {

    /** 2026-12-02 (a Wednesday) 08:01 in Asia/Kolkata. */
    static final Instant NOW = Instant.parse("2026-12-02T02:31:00Z");

    @Mock private MedicationReminderRepository reminderRepository;
    @Mock private ReminderDeliveryRepository deliveryRepository;
    @Mock private NotificationProvider provider;
    @Mock private PlatformTransactionManager txManager;

    private final Map<Long, ReminderDelivery> saved = new HashMap<>();
    private long nextId = 1;

    @BeforeEach
    void setUp() {
        when(provider.name()).thenReturn("mock");
        when(provider.send(any())).thenReturn(new NotificationProvider.DeliveryReceipt(900L));
        when(deliveryRepository.saveAndFlush(any(ReminderDelivery.class))).thenAnswer(inv -> {
            ReminderDelivery d = inv.getArgument(0);
            d.setId(nextId++);
            saved.put(d.getId(), d);
            return d;
        });
        when(deliveryRepository.findById(any())).thenAnswer(inv -> Optional.ofNullable(saved.get(inv.<Long>getArgument(0))));
    }

    private ReminderDispatchService service(Instant now) {
        return new ReminderDispatchService(reminderRepository, deliveryRepository, provider, txManager,
                Clock.fixed(now, ZoneOffset.UTC), 5);
    }

    private static MedicationReminder reminder(long id, String time, String zone) {
        MedicationReminder r = new MedicationReminder();
        r.setId(id);
        r.setPatient(user(PATIENT_A, Role.PATIENT, "Asha"));
        r.setMedicineName("Dolo 650");
        r.setDosage("650 mg");
        r.setInstructions("After food");
        r.setReminderTime(LocalTime.parse(time));
        r.setTimezone(zone);
        r.setStartDate(LocalDate.parse("2026-12-01"));
        return r;
    }

    private void candidates(MedicationReminder... rs) {
        when(reminderRepository.findSchedulable(any(), any())).thenReturn(List.of(rs));
    }

    @Test
    void dueReminder_isDeliveredOnceWithMessage() {
        candidates(reminder(1, "08:00", "Asia/Kolkata"));

        assertEquals(1, service(NOW).dispatchDue());

        ArgumentCaptor<NotificationMessage> msg = ArgumentCaptor.forClass(NotificationMessage.class);
        verify(provider).send(msg.capture());
        assertEquals(PATIENT_A, msg.getValue().userId());
        assertEquals(NotificationType.MEDICATION_REMINDER, msg.getValue().type());
        assertEquals("Time to take Dolo 650", msg.getValue().title());
        assertEquals("Scheduled for 8:00 AM · 650 mg · After food", msg.getValue().body());
        ReminderDelivery d = saved.get(1L);
        assertEquals(Instant.parse("2026-12-02T02:30:00Z"), d.getScheduledFor());
        assertEquals(DeliveryStatus.SENT, d.getStatus());
        assertEquals(900L, d.getNotificationId());
        assertEquals("mock", d.getProvider());
        assertNotNull(d.getSentAt());
    }

    @Test
    void occurrenceAlreadyClaimed_isNotSentAgain() {
        candidates(reminder(1, "08:00", "Asia/Kolkata"));
        when(deliveryRepository.existsByReminderIdAndScheduledFor(1L, Instant.parse("2026-12-02T02:30:00Z")))
                .thenReturn(true);

        assertEquals(0, service(NOW).dispatchDue());
        verify(provider, never()).send(any());
    }

    @Test
    void concurrentClaimLosingTheUniqueConstraint_isSkipped() {
        candidates(reminder(1, "08:00", "Asia/Kolkata"));
        when(deliveryRepository.saveAndFlush(any())).thenThrow(new DataIntegrityViolationException("uq_delivery_occurrence"));

        assertEquals(0, service(NOW).dispatchDue());
        verify(provider, never()).send(any());
    }

    @Test
    void occurrenceOlderThanCatchUpWindow_isSkipped() {
        candidates(reminder(1, "07:50", "Asia/Kolkata")); // 11 minutes ago
        assertEquals(0, service(NOW).dispatchDue());
        verify(provider, never()).send(any());
    }

    @Test
    void futureOccurrence_isNotSentEarly() {
        candidates(reminder(1, "08:02", "Asia/Kolkata"));
        assertEquals(0, service(NOW).dispatchDue());
    }

    @Test
    void reminderTimeIsInterpretedInItsOwnZone() {
        candidates(reminder(1, "08:00", "Europe/London")); // 08:00 London = 08:00Z, hours away
        assertEquals(0, service(NOW).dispatchDue());
        assertEquals(1, service(Instant.parse("2026-12-02T08:00:30Z")).dispatchDue());
    }

    @Test
    void inactiveEndedNotStartedAndWrongWeekday_areNotTriggered() {
        MedicationReminder inactive = reminder(1, "08:00", "Asia/Kolkata");
        inactive.setActive(false);
        MedicationReminder ended = reminder(2, "08:00", "Asia/Kolkata");
        ended.setEndDate(LocalDate.parse("2026-12-01"));
        MedicationReminder future = reminder(3, "08:00", "Asia/Kolkata");
        future.setStartDate(LocalDate.parse("2026-12-03"));
        MedicationReminder weekdays = reminder(4, "08:00", "Asia/Kolkata");
        weekdays.setDaysOfWeek(EnumSet.of(DayOfWeek.MONDAY, DayOfWeek.FRIDAY)); // NOW is a Wednesday
        candidates(inactive, ended, future, weekdays);

        assertEquals(0, service(NOW).dispatchDue());
        verify(provider, never()).send(any());
    }

    @Test
    void selectedWeekday_isTriggered() {
        MedicationReminder r = reminder(1, "08:00", "Asia/Kolkata");
        r.setDaysOfWeek(EnumSet.of(DayOfWeek.WEDNESDAY));
        candidates(r);
        assertEquals(1, service(NOW).dispatchDue());
    }

    @Test
    void lateEveningOccurrenceIsStillDeliveredJustAfterLocalMidnight() {
        candidates(reminder(1, "23:58", "Asia/Kolkata"));
        // 2026-12-03 00:01 IST = 2026-12-02 18:31Z: the due occurrence belongs to the previous local day
        assertEquals(1, service(Instant.parse("2026-12-02T18:31:00Z")).dispatchDue());
        assertEquals(Instant.parse("2026-12-02T18:28:00Z"), saved.get(1L).getScheduledFor());
    }

    @Test
    void providerFailure_isRecordedAndDoesNotStopOtherReminders() {
        candidates(reminder(1, "08:00", "Asia/Kolkata"), reminder(2, "08:01", "Asia/Kolkata"));
        when(provider.send(any()))
                .thenThrow(new NotificationException("inbox unavailable"))
                .thenReturn(new NotificationProvider.DeliveryReceipt(901L));

        assertEquals(1, service(NOW).dispatchDue());
        assertEquals(DeliveryStatus.FAILED, saved.get(1L).getStatus());
        assertEquals("inbox unavailable", saved.get(1L).getError());
        assertNull(saved.get(1L).getSentAt());
        assertEquals(DeliveryStatus.SENT, saved.get(2L).getStatus());
    }

    @Test
    void messageWithoutDosageOrInstructions_isStillComplete() {
        NotificationMessage m = ReminderDispatchService.message(new ReminderDispatchService.Due(
                1L, PATIENT_A, "Vitamin D", null, null, "9:00 PM", NOW));
        assertEquals("Scheduled for 9:00 PM", m.body());
        assertEquals("/reminders", m.link());
    }
}
