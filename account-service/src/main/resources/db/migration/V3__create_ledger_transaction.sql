-- One movement of money in the double-entry ledger. Its two sides are statement_entry rows: a DEBIT on the
-- account that pays and a CREDIT of the same amount on the account that receives.

CREATE TABLE ledger_transaction (
    id           UUID         PRIMARY KEY,
    description  VARCHAR(140),
    booked_at    TIMESTAMP WITH TIME ZONE NOT NULL
);

-- Null only for entries that are older than the ledger. An account appears at most once per transaction.
ALTER TABLE statement_entry ADD COLUMN transaction_id UUID;
ALTER TABLE statement_entry ADD CONSTRAINT fk_statement_entry_transaction
    FOREIGN KEY (transaction_id) REFERENCES ledger_transaction (id);
ALTER TABLE statement_entry ADD CONSTRAINT uk_statement_entry_transaction_account
    UNIQUE (transaction_id, account_id);

-- The last line of defence for the "no overdraft" rule in Account.withdraw.
ALTER TABLE account ADD CONSTRAINT ck_account_balance CHECK (balance >= 0);
