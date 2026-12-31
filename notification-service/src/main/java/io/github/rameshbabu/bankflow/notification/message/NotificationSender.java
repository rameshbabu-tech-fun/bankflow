package io.github.rameshbabu.bankflow.notification.message;

/** Delivers a message to a customer, for example by email or SMS. */
public interface NotificationSender {

    /** Must throw if the message could not be handed over, so that it is tried again. */
    void send(Notification notification);
}
