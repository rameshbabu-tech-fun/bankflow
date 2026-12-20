package io.github.rameshbabu.bankflow.account.account;

/**
 * Lifecycle of an account: {@code ACTIVE <-> FROZEN -> CLOSED}. A closed account never reopens.
 */
public enum AccountStatus {
    /** Money can go in and out. */
    ACTIVE,
    /** Temporarily blocked, for example on suspected fraud. No money moves. */
    FROZEN,
    /** Permanently closed. Only allowed once the balance is zero. */
    CLOSED
}
