package io.github.rameshbabu.bankflow.notification.event;

/** The message is broken. Trying again cannot help, so it goes to the dead-letter topic at once. */
class UnreadableEventException extends RuntimeException {

    /** The message is logged, so it must not quote the event. */
    UnreadableEventException(String message) {
        super(message);
    }
}
