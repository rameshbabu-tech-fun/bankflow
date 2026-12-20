-- Customers and their bank accounts.
-- Money is stored as NUMERIC(19,4) plus an ISO-4217 currency code, never as a floating-point type.

CREATE TABLE customer (
    id          UUID         PRIMARY KEY,
    first_name  VARCHAR(100) NOT NULL,
    last_name   VARCHAR(100) NOT NULL,
    email       VARCHAR(254) NOT NULL,
    created_at  TIMESTAMP WITH TIME ZONE NOT NULL,
    version     BIGINT       NOT NULL,
    CONSTRAINT uk_customer_email UNIQUE (email)
);

CREATE TABLE account (
    id              UUID          PRIMARY KEY,
    account_number  VARCHAR(12)   NOT NULL,
    customer_id     UUID          NOT NULL,
    type            VARCHAR(20)   NOT NULL,
    status          VARCHAR(20)   NOT NULL,
    currency        VARCHAR(3)    NOT NULL,
    balance         NUMERIC(19,4) NOT NULL,
    opened_at       TIMESTAMP WITH TIME ZONE NOT NULL,
    version         BIGINT        NOT NULL,
    CONSTRAINT uk_account_number   UNIQUE (account_number),
    CONSTRAINT fk_account_customer FOREIGN KEY (customer_id) REFERENCES customer (id),
    CONSTRAINT ck_account_type     CHECK (type IN ('CHECKING', 'SAVINGS')),
    CONSTRAINT ck_account_status   CHECK (status IN ('ACTIVE', 'FROZEN', 'CLOSED'))
);

CREATE INDEX ix_account_customer_id ON account (customer_id);
