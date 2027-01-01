package io.github.rameshbabu.bankflow.transfer.account;

/** The account-service gave no usable answer, so it is not known whose account it is. */
public class AccountsUnavailableException extends RuntimeException {

    public AccountsUnavailableException(Throwable cause) {
        super("The account-service did not answer", cause);
    }
}
