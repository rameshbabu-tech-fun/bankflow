-- One row per account that has ever paid. A new transfer locks its payer's row while the daily limit is
-- checked, so two transfers at the same moment cannot both use the last part of the limit.
CREATE TABLE payer (
    account_number VARCHAR(12) PRIMARY KEY
);

-- For adding up what an account has already sent today.
CREATE INDEX ix_transfer_from_account_created ON transfer (from_account_number, created_at);

-- When the ledger was last asked to move the money; null if it never was.
ALTER TABLE transfer ADD COLUMN last_attempt_at TIMESTAMP WITH TIME ZONE;
