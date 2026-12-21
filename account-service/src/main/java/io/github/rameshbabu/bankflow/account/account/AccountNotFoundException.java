package io.github.rameshbabu.bankflow.account.account;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/** Thrown when no account has the requested number. Answered as 404 Not Found. */
@ResponseStatus(HttpStatus.NOT_FOUND)
public class AccountNotFoundException extends RuntimeException {

    public AccountNotFoundException(String accountNumber) {
        super("Account %s was not found".formatted(accountNumber));
    }
}
