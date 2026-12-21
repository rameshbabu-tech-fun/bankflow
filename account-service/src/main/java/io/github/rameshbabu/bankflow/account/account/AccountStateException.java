package io.github.rameshbabu.bankflow.account.account;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/** Thrown when an operation is not allowed in the account's current status. Answered as 409 Conflict. */
@ResponseStatus(HttpStatus.CONFLICT)
public class AccountStateException extends RuntimeException {

    public AccountStateException(String message) {
        super(message);
    }
}
