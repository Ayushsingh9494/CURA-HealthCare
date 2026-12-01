package com.cura.notification.repository;

import com.cura.notification.entity.Notification;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;

/** Repository for {@link Notification}. */
public interface NotificationRepository extends JpaRepository<Notification, Long> {

    /** A user's notifications, newest first. */
    List<Notification> findByUserIdOrderByCreatedAtDescIdDesc(Long userId, Pageable pageable);

    /** Number of unread notifications for a user. */
    long countByUserIdAndReadAtIsNull(Long userId);

    /** Marks all of a user's unread notifications as read. */
    @Modifying
    @Query("UPDATE Notification n SET n.readAt = :now WHERE n.userId = :userId AND n.readAt IS NULL")
    int markAllRead(@Param("userId") Long userId, @Param("now") Instant now);
}
