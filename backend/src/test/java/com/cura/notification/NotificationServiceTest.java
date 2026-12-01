package com.cura.notification;

import com.cura.common.exception.AccessDeniedException;
import com.cura.common.exception.ResourceNotFoundException;
import com.cura.medication.entity.DaysOfWeekConverter;
import com.cura.notification.entity.Notification;
import com.cura.notification.entity.NotificationType;
import com.cura.notification.provider.MockNotificationProvider;
import com.cura.notification.provider.NotificationMessage;
import com.cura.notification.repository.NotificationRepository;
import com.cura.notification.service.NotificationService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Clock;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.EnumSet;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/** In-app notifications, the mock provider, and the weekday converter. */
@ExtendWith(MockitoExtension.class)
class NotificationServiceTest {

    static final Instant NOW = Instant.parse("2026-12-02T02:30:00Z");

    @Mock private NotificationRepository repository;

    private NotificationService service;

    @BeforeEach
    void setUp() {
        service = new NotificationService(repository, Clock.fixed(NOW, ZoneOffset.UTC));
    }

    private static Notification notification(Long id, Long userId) {
        Notification n = new Notification(userId, NotificationType.MEDICATION_REMINDER, "Time to take X", "body", "/reminders", NOW);
        n.setId(id);
        return n;
    }

    @Test
    void markRead_ownNotification_setsReadAtOnce() {
        Notification n = notification(1L, 10L);
        when(repository.findById(1L)).thenReturn(Optional.of(n));

        assertEquals(NOW, service.markRead(1L, 10L).readAt());
        n.setReadAt(Instant.parse("2026-12-01T00:00:00Z"));
        assertEquals(Instant.parse("2026-12-01T00:00:00Z"), service.markRead(1L, 10L).readAt(), "idempotent");
    }

    @Test
    void markRead_someoneElsesNotification_isDenied() {
        when(repository.findById(1L)).thenReturn(Optional.of(notification(1L, 10L)));
        assertThrows(AccessDeniedException.class, () -> service.markRead(1L, 11L));
    }

    @Test
    void markRead_missing_isNotFound() {
        when(repository.findById(9L)).thenReturn(Optional.empty());
        assertThrows(ResourceNotFoundException.class, () -> service.markRead(9L, 10L));
    }

    @Test
    void unreadCountAndMarkAll_delegateForTheCallerOnly() {
        when(repository.countByUserIdAndReadAtIsNull(10L)).thenReturn(3L);
        when(repository.markAllRead(10L, NOW)).thenReturn(3);
        assertEquals(3L, service.unreadCount(10L));
        assertEquals(3, service.markAllRead(10L));
    }

    @Test
    void mockProvider_storesInAppNotificationAndReturnsItsId() {
        when(repository.save(any(Notification.class))).thenAnswer(inv -> {
            Notification n = inv.getArgument(0);
            n.setId(55L);
            return n;
        });
        MockNotificationProvider provider = new MockNotificationProvider(repository, Clock.fixed(NOW, ZoneOffset.UTC));

        var receipt = provider.send(new NotificationMessage(10L, NotificationType.MEDICATION_REMINDER,
                "Time to take Dolo 650", "Scheduled for 8:00 AM", "/reminders"));

        ArgumentCaptor<Notification> saved = ArgumentCaptor.forClass(Notification.class);
        verify(repository).save(saved.capture());
        assertEquals(55L, receipt.notificationId());
        assertEquals(10L, saved.getValue().getUserId());
        assertEquals("Time to take Dolo 650", saved.getValue().getTitle());
        assertEquals(NOW, saved.getValue().getCreatedAt());
        assertNull(saved.getValue().getReadAt());
        assertEquals("mock", provider.name());
    }

    @Test
    void reminderTimeIsStoredAsMinutesAfterMidnightWithoutZoneShift() {
        var c = new com.cura.medication.entity.LocalTimeMinutesConverter();
        assertEquals(1290, c.convertToDatabaseColumn(java.time.LocalTime.of(21, 30)));
        assertEquals(0, c.convertToDatabaseColumn(java.time.LocalTime.MIDNIGHT));
        assertEquals(1439, c.convertToDatabaseColumn(java.time.LocalTime.of(23, 59, 59)));
        assertEquals(java.time.LocalTime.of(21, 30), c.convertToEntityAttribute(1290));
        assertNull(c.convertToDatabaseColumn(null));
    }

    @Test
    void daysOfWeekConverter_roundTripsAndTreatsEveryDayAsNull() {
        DaysOfWeekConverter c = new DaysOfWeekConverter();
        assertEquals("MON,WED,FRI", c.convertToDatabaseColumn(EnumSet.of(DayOfWeek.FRIDAY, DayOfWeek.MONDAY, DayOfWeek.WEDNESDAY)));
        assertEquals(EnumSet.of(DayOfWeek.MONDAY, DayOfWeek.FRIDAY), c.convertToEntityAttribute("MON,FRI"));
        assertNull(c.convertToDatabaseColumn(EnumSet.allOf(DayOfWeek.class)));
        assertNull(c.convertToDatabaseColumn(EnumSet.noneOf(DayOfWeek.class)));
        assertTrue(c.convertToEntityAttribute(null).isEmpty());
    }
}
