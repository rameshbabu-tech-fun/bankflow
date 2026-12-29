package io.github.rameshbabu.bankflow.transfer.outbox;

import java.util.UUID;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

/** Where the rest of the service leaves its events. {@link OutboxRelay} sends them later. */
@Component
public class Outbox {

    private final OutboxEventRepository events;
    private final JsonMapper json;

    Outbox(OutboxEventRepository events, JsonMapper json) {
        this.events = events;
        this.json = json;
    }

    /**
     * Saves an event together with the change that it reports. The caller must already have a transaction
     * (MANDATORY): an event saved on its own could report something that was never saved.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void add(String type, UUID transferId, Object payload) {
        events.save(new OutboxEvent(type, transferId, json.writeValueAsString(payload)));
    }
}
