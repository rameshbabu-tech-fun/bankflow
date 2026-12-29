package io.github.rameshbabu.bankflow.transfer.outbox;

/** Sends events to the outside world. */
public interface EventPublisher {

    /**
     * Sends one event. It must return only when the event has safely arrived, and throw otherwise: after a
     * normal return the event is never sent again.
     */
    void publish(OutboxEvent event);
}
