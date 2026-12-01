package com.cura.medication.repository;

import com.cura.medication.entity.ReminderDelivery;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.Instant;
import java.util.Optional;

/** Repository for {@link ReminderDelivery}. */
public interface ReminderDeliveryRepository extends JpaRepository<ReminderDelivery, Long> {

    /** Whether this occurrence has already been claimed. */
    boolean existsByReminderIdAndScheduledFor(Long reminderId, Instant scheduledFor);

    /** The most recent successful delivery of a reminder. */
    Optional<ReminderDelivery> findFirstByReminderIdAndSentAtIsNotNullOrderBySentAtDesc(Long reminderId);
}
