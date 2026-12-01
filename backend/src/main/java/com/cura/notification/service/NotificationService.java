package com.cura.notification.service;

import com.cura.common.exception.AccessDeniedException;
import com.cura.common.exception.ResourceNotFoundException;
import com.cura.notification.dto.NotificationResponse;
import com.cura.notification.entity.Notification;
import com.cura.notification.repository.NotificationRepository;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Objects;

/** Reading and acknowledging a user's in-app notifications. Users only ever see their own. */
@Service
public class NotificationService {

    static final int MAX_RESULTS = 50;

    private final NotificationRepository repository;
    private final Clock clock;

    public NotificationService(NotificationRepository repository, Clock clock) {
        this.repository = repository;
        this.clock = clock;
    }

    /** The user's most recent notifications (up to 50), newest first. */
    @Transactional(readOnly = true)
    public List<NotificationResponse> list(Long userId) {
        return repository.findByUserIdOrderByCreatedAtDescIdDesc(userId, PageRequest.of(0, MAX_RESULTS))
                .stream().map(NotificationResponse::from).toList();
    }

    /** Number of unread notifications (for the navbar badge). */
    @Transactional(readOnly = true)
    public long unreadCount(Long userId) {
        return repository.countByUserIdAndReadAtIsNull(userId);
    }

    /**
     * Marks one notification as read (idempotent).
     *
     * @throws ResourceNotFoundException if it does not exist
     * @throws AccessDeniedException     if it belongs to another user
     */
    @Transactional
    public NotificationResponse markRead(Long id, Long userId) {
        Notification n = repository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Notification", id));
        if (!Objects.equals(n.getUserId(), userId)) {
            throw new AccessDeniedException("This notification belongs to another user");
        }
        if (n.getReadAt() == null) {
            n.setReadAt(Instant.now(clock));
        }
        return NotificationResponse.from(n);
    }

    /** Marks all of the user's notifications as read; returns how many changed. */
    @Transactional
    public int markAllRead(Long userId) {
        return repository.markAllRead(userId, Instant.now(clock));
    }
}
