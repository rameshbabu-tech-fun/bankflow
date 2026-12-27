package io.github.rameshbabu.bankflow.transfer.ledger;

/** The ledger gave no usable answer, so it is not known whether the money moved. Asking again is safe. */
public class LedgerUnavailableException extends RuntimeException {

    public LedgerUnavailableException(Throwable cause) {
        super("The ledger did not answer", cause);
    }
}
