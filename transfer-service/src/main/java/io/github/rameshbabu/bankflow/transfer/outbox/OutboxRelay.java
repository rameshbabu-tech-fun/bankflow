package io.github.rameshbabu.bankflow.transfer.outbox;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Limit;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Sends the waiting events, again and again in the background.
 *
 * <p>Every event is sent <b>at least once</b>. If the service stops after sending an event but before saving
 * that it did, the event is sent again, so receivers must ignore an event id that they already know.
 */
@Component
class OutboxRelay {

    static final int BATCH_SIZE = 50;

    private static final Logger log = LoggerFactory.getLogger(OutboxRelay.class);

    private final OutboxEventRepository events;
    private final EventPublisher publisher;

    OutboxRelay(OutboxEventRepository events, EventPublisher publisher) {
        this.events = events;
        this.publisher = publisher;
    }

    /**
     * Sends one batch, oldest event first. The transaction stays open meanwhile, because its row locks keep
     * other instances of this service from sending the same events.
     *
     * <p>At the first failure it stops: the receiver is probably down, and the next run tries again. What was
     * sent before the failure is still marked as published.
     */
    @Scheduled(
            initialDelayString = "${bankflow.outbox.poll-interval}",
            fixedDelayString = "${bankflow.outbox.poll-interval}")
    @Transactional
    public void publishWaiting() {
        for (OutboxEvent event : events.findByPublishedAtIsNullOrderByCreatedAtAscIdAsc(Limit.of(BATCH_SIZE))) {
            try {
                publisher.publish(event);
            } catch (RuntimeException ex) {
                log.warn("Could not publish {}, trying again later", event, ex);
                return;
            }
            event.markPublished();
        }
    }
}
