package io.github.rameshbabu.bankflow.account.account;

/** Thrown when no account has the requested number. */
public class AccountNotFoundException extends RuntimeException {

    public AccountNotFoundException(String accountNumber) {
        super("Account %s was not found".formatted(accountNumber));
    }
}
