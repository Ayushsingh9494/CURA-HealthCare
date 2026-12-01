package com.cura.notification.provider;

import com.cura.notification.entity.NotificationType;

/**
 * What to deliver and to whom. {@code title} and {@code body} may contain health information,
 * so providers must never write them to logs.
 *
 * @param link optional in-app path the notification opens, e.g. {@code /reminders}
 */
public record NotificationMessage(Long userId, NotificationType type, String title, String body, String link) {
}
