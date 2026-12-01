package com.cura.notification.provider;

/**
 * Delivers a notification to a user. Implementations are selected with {@code cura.notification.provider};
 * the default {@code mock} writes to the in-app inbox. An email/SMS/push provider can replace it without changing
 * callers.
 */
public interface NotificationProvider {

    /**
     * Delivers one message.
     *
     * @return delivery receipt; {@code notificationId} is set when an in-app notification was created
     * @throws NotificationException if delivery failed
     */
    DeliveryReceipt send(NotificationMessage message);

    /** Short identifier stored with each delivery, e.g. {@code mock}. */
    String name();

    /** Result of a successful delivery. */
    record DeliveryReceipt(Long notificationId) {
    }
}
