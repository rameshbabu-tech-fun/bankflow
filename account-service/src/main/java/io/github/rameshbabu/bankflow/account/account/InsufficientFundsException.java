package io.github.rameshbabu.bankflow.account.account;

import io.github.rameshbabu.bankflow.common.Money;

/** Thrown when a withdrawal is larger than the available balance. */
public class InsufficientFundsException extends RuntimeException {

    public InsufficientFundsException(String accountNumber, Money balance, Money requested) {
        super("Account %s has %s, cannot withdraw %s".formatted(accountNumber, balance, requested));
    }
}
