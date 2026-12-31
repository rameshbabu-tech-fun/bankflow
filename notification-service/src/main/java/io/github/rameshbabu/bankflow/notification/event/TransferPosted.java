package io.github.rameshbabu.bankflow.notification.event;

import io.github.rameshbabu.bankflow.common.Money;
import java.math.BigDecimal;
import java.util.Currency;

/**
 * The event of the transfer-service, with only the fields that this service needs. Other fields are ignored,
 * so the transfer-service can add some without breaking this one. An incomplete event cannot be created.
 */
record TransferPosted(String fromAccountNumber, String toAccountNumber, BigDecimal amount, Currency currency) {

    static final String TYPE = "TransferPosted";

    TransferPosted {
        requireAccountNumber(fromAccountNumber);
        requireAccountNumber(toAccountNumber);
        if (!new Money(amount, currency).isPositive()) {
            throw new IllegalArgumentException("amount must be positive");
        }
    }

    Money money() {
        return new Money(amount, currency);
    }

    private static void requireAccountNumber(String value) {
        if (value == null || !value.matches("[0-9]{12}")) {
            throw new IllegalArgumentException("an account number must have 12 digits");
        }
    }
}
