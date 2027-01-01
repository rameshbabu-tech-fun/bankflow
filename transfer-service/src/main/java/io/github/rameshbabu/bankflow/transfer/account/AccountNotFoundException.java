package io.github.rameshbabu.bankflow.transfer.account;

/** The caller has no account with this number. It may not exist, or belong to someone else. */
public class AccountNotFoundException extends RuntimeException {

    public AccountNotFoundException(String accountNumber) {
        super("Account %s was not found".formatted(accountNumber));
    }
}
