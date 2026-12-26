-- The client's key for one transfer request. The unique constraint stops a repeated request from becoming a
-- second transfer.

ALTER TABLE transfer ADD COLUMN idempotency_key UUID;
-- Transfers from before this column get their own id as key: unique, and never sent by a client.
UPDATE transfer SET idempotency_key = id;
ALTER TABLE transfer ALTER COLUMN idempotency_key SET NOT NULL;
ALTER TABLE transfer ADD CONSTRAINT uk_transfer_idempotency_key UNIQUE (idempotency_key);
