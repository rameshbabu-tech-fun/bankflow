package io.github.rameshbabu.bankflow.account.account;

/** Thrown when an operation is not allowed in the account's current status. */
public class AccountStateException extends RuntimeException {

    public AccountStateException(String message) {
        super(message);
    }
}
