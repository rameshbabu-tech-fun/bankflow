package io.github.rameshbabu.bankflow.notification.message;

import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Sends messages, and remembers them so that a repeated event does not send them again. */
@Service
public class NotificationService {

    private static final Logger log = LoggerFactory.getLogger(NotificationService.class);

    private final NotificationRepository notifications;
    private final NotificationSender sender;

    NotificationService(NotificationRepository notifications, NotificationSender sender) {
        this.notifications = notifications;
        this.sender = sender;
    }

    /**
     * Sends the message, unless this account already got one for this event.
     *
     * <p>The row is written ({@code flush}) before the message is sent. If another instance is working on the
     * same event, the unique constraint makes this one wait there and then fail, before it sends anything. If
     * sending fails, the row is rolled back, so the next attempt sends again.
     *
     * <p>One gap remains: if the service stops after sending but before the commit, the message is sent
     * twice. A customer who gets a message twice is better off than one who never gets it.
     */
    @Transactional
    public void notifyOnce(UUID eventId, String accountNumber, String message) {
        var notification = new Notification(eventId, accountNumber, message);
        if (notifications.existsByEventIdAndAccountNumber(eventId, accountNumber)) {
            log.info("Already sent, skipping {}", notification);
            return;
        }
        notifications.saveAndFlush(notification);
        sender.send(notification);
    }
}
