package com.cura.notification.dto;

import com.cura.notification.entity.Notification;
import com.cura.notification.entity.NotificationType;

import java.time.Instant;

/** An in-app notification as shown to its recipient. */
public record NotificationResponse(
        Long id,
        NotificationType type,
        String title,
        String body,
        String link,
        Instant createdAt,
        Instant readAt
) {
    /** Maps an entity to its DTO. */
    public static NotificationResponse from(Notification n) {
        return new NotificationResponse(n.getId(), n.getType(), n.getTitle(), n.getBody(), n.getLink(),
                n.getCreatedAt(), n.getReadAt());
    }
}
