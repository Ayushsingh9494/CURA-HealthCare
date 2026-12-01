package com.cura.notification.provider;

import com.cura.notification.entity.Notification;
import com.cura.notification.repository.NotificationRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Instant;

/**
 * Default provider ({@code cura.notification.provider=mock}): "delivers" by storing an in-app notification
 * and logging that it did so. No email, SMS or push is sent — clearly a simulation for the prototype.
 *
 * <p>Logs contain only ids and the type, never the title/body (which may name a medicine).
 */
@Component
@ConditionalOnProperty(name = "cura.notification.provider", havingValue = "mock", matchIfMissing = true)
public class MockNotificationProvider implements NotificationProvider {

    private static final Logger log = LoggerFactory.getLogger(MockNotificationProvider.class);

    private final NotificationRepository repository;
    private final Clock clock;

    public MockNotificationProvider(NotificationRepository repository, Clock clock) {
        this.repository = repository;
        this.clock = clock;
    }

    @Override
    public DeliveryReceipt send(NotificationMessage m) {
        Notification saved = repository.save(new Notification(
                m.userId(), m.type(), m.title(), m.body(), m.link(), Instant.now(clock)));
        log.info("[MOCK NOTIFICATION] {} delivered in-app to user {} (notification {})",
                m.type(), m.userId(), saved.getId());
        return new DeliveryReceipt(saved.getId());
    }

    @Override
    public String name() {
        return "mock";
    }
}
