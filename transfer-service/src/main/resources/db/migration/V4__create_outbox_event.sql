-- Events that other services must hear about. Each one is saved in the same database transaction as the change it
-- reports, and sent afterwards. Transfers from before this table get no event.

CREATE TABLE outbox_event (
    id            UUID         PRIMARY KEY,
    type          VARCHAR(60)  NOT NULL,
    transfer_id   UUID         NOT NULL,
    payload       TEXT         NOT NULL, -- JSON
    created_at    TIMESTAMP WITH TIME ZONE NOT NULL,
    published_at  TIMESTAMP WITH TIME ZONE, -- null while the event waits to be sent
    CONSTRAINT fk_outbox_event_transfer FOREIGN KEY (transfer_id) REFERENCES transfer (id),
    -- A transfer is posted once, so it is reported once.
    CONSTRAINT uk_outbox_event_transfer_type UNIQUE (transfer_id, type)
);

-- For finding the waiting events, oldest first.
CREATE INDEX ix_outbox_event_waiting ON outbox_event (published_at, created_at);
