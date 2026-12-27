package io.github.rameshbabu.bankflow.transfer.transfer;

/** Why a transfer was refused. */
public enum RejectionReason {
    ACCOUNT_NOT_FOUND,
    ACCOUNT_NOT_ACTIVE,
    CURRENCY_MISMATCH,
    INSUFFICIENT_FUNDS,
    DAILY_LIMIT_EXCEEDED
}
