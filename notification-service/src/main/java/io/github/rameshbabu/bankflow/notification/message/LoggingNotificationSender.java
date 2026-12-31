package io.github.rameshbabu.bankflow.notification.message;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/** Simulates an email or SMS with a line in the log. */
@Component
class LoggingNotificationSender implements NotificationSender {

    private static final Logger log = LoggerFactory.getLogger(LoggingNotificationSender.class);

    @Override
    public void send(Notification notification) {
        log.info(
                "Message to the owner of account {}: {}",
                MaskedAccount.of(notification.getAccountNumber()),
                notification.getMessage());
    }
}
