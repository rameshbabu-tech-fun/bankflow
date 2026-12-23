-- One line on an account's statement: money that came in (CREDIT) or went out (DEBIT).
-- The amount is always positive and in the account's currency; the type gives the direction.

CREATE TABLE statement_entry (
    id             UUID          PRIMARY KEY,
    account_id     UUID          NOT NULL,
    type           VARCHAR(10)   NOT NULL,
    amount         NUMERIC(19,4) NOT NULL,
    balance_after  NUMERIC(19,4) NOT NULL,
    description    VARCHAR(200)  NOT NULL,
    booked_at      TIMESTAMP WITH TIME ZONE NOT NULL,
    CONSTRAINT fk_statement_entry_account FOREIGN KEY (account_id) REFERENCES account (id),
    CONSTRAINT ck_statement_entry_type    CHECK (type IN ('CREDIT', 'DEBIT')),
    CONSTRAINT ck_statement_entry_amount  CHECK (amount > 0)
);

-- Statements are always read for one account, by date.
CREATE INDEX ix_statement_entry_account_booked_at ON statement_entry (account_id, booked_at);
