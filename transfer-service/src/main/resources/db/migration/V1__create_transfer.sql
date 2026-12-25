-- A request to move money from one account to another, and how it ended.
-- Accounts live in the account-service's own database, so they are referenced by number, without a foreign key.

CREATE TABLE transfer (
    id                   UUID          PRIMARY KEY,
    from_account_number  VARCHAR(12)   NOT NULL,
    to_account_number    VARCHAR(12)   NOT NULL,
    amount               NUMERIC(19,4) NOT NULL,
    currency             VARCHAR(3)    NOT NULL,
    description          VARCHAR(140),
    status               VARCHAR(20)   NOT NULL,
    rejection_reason     VARCHAR(40),
    created_at           TIMESTAMP WITH TIME ZONE NOT NULL,
    completed_at         TIMESTAMP WITH TIME ZONE,
    version              BIGINT        NOT NULL,
    CONSTRAINT ck_transfer_amount    CHECK (amount > 0),
    CONSTRAINT ck_transfer_accounts  CHECK (from_account_number <> to_account_number),
    CONSTRAINT ck_transfer_status    CHECK (status IN ('PENDING', 'POSTED', 'REJECTED')),
    -- A reason exists exactly when the transfer was rejected, an end time exactly when it is finished.
    CONSTRAINT ck_transfer_rejection CHECK ((status = 'REJECTED') = (rejection_reason IS NOT NULL)),
    CONSTRAINT ck_transfer_completed CHECK ((status = 'PENDING') = (completed_at IS NULL))
);
