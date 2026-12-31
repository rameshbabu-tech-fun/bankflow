package io.github.rameshbabu.bankflow.notification.event;

import io.github.rameshbabu.bankflow.notification.message.MaskedAccount;
import io.github.rameshbabu.bankflow.notification.message.NotificationService;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Profile;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

/**
 * Receives the events of the transfer-service. An exception from here means "not done": {@link KafkaConfiguration}
 * says how often the event is tried again and where it goes in the end.
 */
@Component
@Profile("kafka")
class TransferEventListener {

    static final String EVENT_ID = "event-id";
    static final String EVENT_TYPE = "event-type";

    private static final Logger log = LoggerFactory.getLogger(TransferEventListener.class);

    private final NotificationService notifications;
    private final JsonMapper json;

    TransferEventListener(NotificationService notifications, JsonMapper json) {
        this.notifications = notifications;
        this.json = json;
    }

    /**
     * Tells both sides about the transfer. Each message is a transaction of its own: if the second one fails, a
     * new attempt does not send the first one again.
     */
    @KafkaListener(topics = "${bankflow.transfer-events.topic}")
    void receive(ConsumerRecord<String, String> message) {
        String type = header(message, EVENT_TYPE);
        if (!TransferPosted.TYPE.equals(type)) {
            log.debug("Ignoring an event of type {}", type); // there may be more types one day
            return;
        }
        UUID eventId = eventId(message);
        TransferPosted event = read(message.value());

        notifications.notifyOnce(
                eventId,
                event.fromAccountNumber(),
                "You sent %s to account %s.".formatted(event.money(), MaskedAccount.of(event.toAccountNumber())));
        notifications.notifyOnce(
                eventId,
                event.toAccountNumber(),
                "You received %s from account %s."
                        .formatted(event.money(), MaskedAccount.of(event.fromAccountNumber())));
    }

    private static UUID eventId(ConsumerRecord<String, String> message) {
        try {
            return UUID.fromString(header(message, EVENT_ID));
        } catch (IllegalArgumentException ex) {
            throw new UnreadableEventException("The header " + EVENT_ID + " is not a UUID");
        }
    }

    private static String header(ConsumerRecord<String, String> message, String name) {
        var header = message.headers().lastHeader(name);
        if (header == null || header.value() == null) {
            throw new UnreadableEventException("The header " + name + " is missing");
        }
        return new String(header.value(), StandardCharsets.UTF_8);
    }

    private TransferPosted read(String value) {
        TransferPosted event;
        try {
            event = value == null ? null : json.readValue(value, TransferPosted.class);
        } catch (JacksonException ex) {
            // Without the cause: its text can quote the event.
            throw new UnreadableEventException("Not a valid %s event (%s)"
                    .formatted(TransferPosted.TYPE, ex.getClass().getSimpleName()));
        }
        if (event == null) {
            throw new UnreadableEventException("The event is empty");
        }
        return event;
    }
}
