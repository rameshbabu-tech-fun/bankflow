package io.github.rameshbabu.bankflow.account.customer;

import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/** Thrown when no customer has the requested id. Answered as 404 Not Found. */
@ResponseStatus(HttpStatus.NOT_FOUND)
public class CustomerNotFoundException extends RuntimeException {

    public CustomerNotFoundException(UUID customerId) {
        super("Customer %s was not found".formatted(customerId));
    }
}
