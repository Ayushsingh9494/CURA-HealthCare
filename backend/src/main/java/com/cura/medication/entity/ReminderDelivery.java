package com.cura.medication.entity;

import jakarta.persistence.*;

import java.time.Instant;

/**
 * One delivery attempt for one reminder occurrence. The unique {@code (reminder_id, scheduled_for)} constraint is
 * what guarantees a reminder never fires twice for the same occurrence.
 */
@Entity
@Table(name = "reminder_deliveries")
public class ReminderDelivery {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "reminder_id", nullable = false, updatable = false)
    private Long reminderId;

    @Column(name = "scheduled_for", nullable = false, updatable = false)
    private Instant scheduledFor;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private DeliveryStatus status = DeliveryStatus.SENDING;

    @Column(name = "provider", length = 50)
    private String provider;

    @Column(name = "error", length = 500)
    private String error;

    @Column(name = "notification_id")
    private Long notificationId;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt = Instant.now();

    @Column(name = "sent_at")
    private Instant sentAt;

    public ReminderDelivery() {
    }

    public ReminderDelivery(Long reminderId, Instant scheduledFor, Instant createdAt) {
        this.reminderId = reminderId;
        this.scheduledFor = scheduledFor;
        this.createdAt = createdAt;
    }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public Long getReminderId() { return reminderId; }
    public Instant getScheduledFor() { return scheduledFor; }
    public DeliveryStatus getStatus() { return status; }
    public void setStatus(DeliveryStatus status) { this.status = status; }
    public String getProvider() { return provider; }
    public void setProvider(String provider) { this.provider = provider; }
    public String getError() { return error; }
    public void setError(String error) { this.error = error; }
    public Long getNotificationId() { return notificationId; }
    public void setNotificationId(Long notificationId) { this.notificationId = notificationId; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getSentAt() { return sentAt; }
    public void setSentAt(Instant sentAt) { this.sentAt = sentAt; }
}
