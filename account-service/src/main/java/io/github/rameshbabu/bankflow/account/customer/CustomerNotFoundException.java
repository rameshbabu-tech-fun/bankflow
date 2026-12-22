package io.github.rameshbabu.bankflow.account.customer;

import java.util.UUID;

/** Thrown when no customer has the requested id. */
public class CustomerNotFoundException extends RuntimeException {

    public CustomerNotFoundException(UUID customerId) {
        super("Customer %s was not found".formatted(customerId));
    }
}
