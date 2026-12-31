-- One message to the owner of one account about one event. A row exists only if the message was sent.

CREATE TABLE notification (
    id              UUID          PRIMARY KEY,
    event_id        UUID          NOT NULL, -- from the header "event-id" of the Kafka message
    account_number  VARCHAR(12)   NOT NULL,
    message         VARCHAR(200)  NOT NULL,
    sent_at         TIMESTAMP WITH TIME ZONE NOT NULL,
    -- An event can arrive more than once, but nobody gets the same message twice.
    CONSTRAINT uk_notification_event_account UNIQUE (event_id, account_number)
);
