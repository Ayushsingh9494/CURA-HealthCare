package com.cura.medication.service;

import com.cura.medication.entity.DeliveryStatus;
import com.cura.medication.entity.MedicationReminder;
import com.cura.medication.entity.ReminderDelivery;
import com.cura.medication.repository.MedicationReminderRepository;
import com.cura.medication.repository.ReminderDeliveryRepository;
import com.cura.notification.entity.NotificationType;
import com.cura.notification.provider.NotificationMessage;
import com.cura.notification.provider.NotificationProvider;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Finds reminder occurrences that are due and delivers each exactly once.
 *
 * <p>For every active reminder, today's and yesterday's occurrence (in the reminder's own time zone) is due when it
 * lies in {@code (now - catchUp, now]}. Older occurrences, for example while the server was down, are skipped rather
 * than sent late. Delivery is idempotent: an occurrence is claimed by inserting a {@code reminder_deliveries} row,
 * and the unique {@code (reminder_id, scheduled_for)} constraint rejects any second claim (an overlapping run, a
 * restart, or a second server). Each occurrence uses its own short transactions, so one failure never blocks the
 * others. Logs contain ids only, never medicine names.
 */
@Service
public class ReminderDispatchService {

    private static final Logger log = LoggerFactory.getLogger(ReminderDispatchService.class);
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("h:mm a", Locale.ENGLISH);

    private final MedicationReminderRepository reminderRepository;
    private final ReminderDeliveryRepository deliveryRepository;
    private final NotificationProvider notificationProvider;
    private final TransactionTemplate tx;
    private final TransactionTemplate readTx;
    private final Clock clock;
    private final Duration catchUp;

    public ReminderDispatchService(MedicationReminderRepository reminderRepository,
                                   ReminderDeliveryRepository deliveryRepository,
                                   NotificationProvider notificationProvider,
                                   PlatformTransactionManager transactionManager,
                                   Clock clock,
                                   @Value("${cura.reminders.catch-up-minutes:5}") long catchUpMinutes) {
        this.reminderRepository = reminderRepository;
        this.deliveryRepository = deliveryRepository;
        this.notificationProvider = notificationProvider;
        this.tx = new TransactionTemplate(transactionManager);
        this.tx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        this.readTx = new TransactionTemplate(transactionManager);
        this.readTx.setReadOnly(true);
        this.clock = clock;
        this.catchUp = Duration.ofMinutes(Math.max(1, catchUpMinutes));
    }

    /**
     * Delivers every occurrence that is due now and has not been delivered yet.
     *
     * @return number of reminders delivered successfully in this run
     */
    public int dispatchDue() {
        Instant now = Instant.now(clock);
        List<Due> due = findDue(now);
        int sent = 0;
        for (Due d : due) {
            if (deliver(d)) {
                sent++;
            }
        }
        if (!due.isEmpty()) {
            log.info("Reminder run: {} due, {} delivered", due.size(), sent);
        }
        return sent;
    }

    /** Due, not-yet-claimed occurrences, copied out of the persistence context. */
    List<Due> findDue(Instant now) {
        Instant earliest = now.minus(catchUp);
        LocalDate utcToday = LocalDate.ofInstant(now, ZoneOffset.UTC);
        // +-2 days covers every time zone offset; the exact check is per reminder, in its own zone
        List<Due> result = readTx.execute(status -> {
            List<Due> found = new ArrayList<>();
            for (MedicationReminder r : reminderRepository.findSchedulable(utcToday.minusDays(2), utcToday.plusDays(2))) {
                LocalDate localToday = LocalDate.ofInstant(now, r.zone());
                for (LocalDate day : List.of(localToday.minusDays(1), localToday)) {
                    if (!r.firesOn(day)) {
                        continue;
                    }
                    Instant at = r.occurrenceOn(day);
                    if (at.isAfter(earliest) && !at.isAfter(now)) {
                        found.add(new Due(r.getId(), r.getPatient().getId(), r.getMedicineName(), r.getDosage(),
                                r.getInstructions(), r.getReminderTime().format(TIME), at));
                    }
                }
            }
            return found;
        });
        return result == null ? List.of() : result;
    }

    /** Claims, sends and records one occurrence. Returns true if it was delivered by this call. */
    boolean deliver(Due d) {
        Long deliveryId;
        try {
            deliveryId = tx.execute(status -> {
                if (deliveryRepository.existsByReminderIdAndScheduledFor(d.reminderId(), d.scheduledFor())) {
                    return null;
                }
                return deliveryRepository.saveAndFlush(
                        new ReminderDelivery(d.reminderId(), d.scheduledFor(), Instant.now(clock))).getId();
            });
        } catch (DataIntegrityViolationException e) {
            deliveryId = null; // another run claimed it first
        }
        if (deliveryId == null) {
            return false;
        }

        Long notificationId = null;
        String error = null;
        try {
            notificationId = notificationProvider.send(message(d)).notificationId();
        } catch (RuntimeException e) {
            error = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
            log.warn("Reminder {} delivery {} failed: {}", d.reminderId(), deliveryId, e.getClass().getSimpleName());
        }

        final Long id = deliveryId;
        final Long nid = notificationId;
        final String err = error;
        tx.executeWithoutResult(status -> deliveryRepository.findById(id).ifPresent(del -> {
            del.setProvider(notificationProvider.name());
            if (err == null) {
                del.setStatus(DeliveryStatus.SENT);
                del.setSentAt(Instant.now(clock));
                del.setNotificationId(nid);
            } else {
                del.setStatus(DeliveryStatus.FAILED);
                del.setError(err.length() > 500 ? err.substring(0, 500) : err);
            }
        }));
        return err == null;
    }

    static NotificationMessage message(Due d) {
        StringBuilder body = new StringBuilder("Scheduled for ").append(d.timeLabel());
        if (d.dosage() != null) {
            body.append(" · ").append(d.dosage());
        }
        if (d.instructions() != null) {
            body.append(" · ").append(d.instructions());
        }
        return new NotificationMessage(d.patientId(), NotificationType.MEDICATION_REMINDER,
                "Time to take " + d.medicineName(), body.toString(), "/reminders");
    }

    /** One occurrence to deliver. */
    record Due(Long reminderId, Long patientId, String medicineName, String dosage, String instructions,
               String timeLabel, Instant scheduledFor) {
    }
}
