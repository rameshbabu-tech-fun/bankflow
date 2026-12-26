-- The caller's key for one transfer. The unique constraint is what stops the same request from being booked
-- twice, even when both copies arrive at the same moment.

ALTER TABLE ledger_transaction ADD COLUMN idempotency_key UUID;
-- Transactions from before this column get their own id as key: unique, and never sent by a caller.
UPDATE ledger_transaction SET idempotency_key = id;
ALTER TABLE ledger_transaction ALTER COLUMN idempotency_key SET NOT NULL;
ALTER TABLE ledger_transaction ADD CONSTRAINT uk_ledger_transaction_idempotency_key UNIQUE (idempotency_key);
