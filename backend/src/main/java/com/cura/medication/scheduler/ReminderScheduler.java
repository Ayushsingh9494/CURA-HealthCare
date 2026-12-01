package com.cura.medication.scheduler;

import com.cura.medication.service.ReminderDispatchService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;

/**
 * Runs the reminder dispatcher at the start of every minute. Disabled with
 * {@code cura.reminders.scheduler.enabled=false} (the test profile does this; tests call the dispatcher directly).
 */
@Configuration
@EnableScheduling
@ConditionalOnProperty(name = "cura.reminders.scheduler.enabled", havingValue = "true", matchIfMissing = true)
public class ReminderScheduler {

    private static final Logger log = LoggerFactory.getLogger(ReminderScheduler.class);

    private final ReminderDispatchService dispatchService;

    public ReminderScheduler(ReminderDispatchService dispatchService) {
        this.dispatchService = dispatchService;
    }

    /** Checks for due reminders every minute; a failure is logged and the next minute runs normally. */
    @Scheduled(cron = "0 * * * * *")
    public void run() {
        try {
            dispatchService.dispatchDue();
        } catch (RuntimeException e) {
            log.error("Reminder run failed: {}", e.getClass().getSimpleName(), e);
        }
    }
}
