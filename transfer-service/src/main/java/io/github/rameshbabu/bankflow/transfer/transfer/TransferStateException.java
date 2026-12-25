package io.github.rameshbabu.bankflow.transfer.transfer;

/** Thrown when an operation is not allowed in the transfer's current status. */
public class TransferStateException extends RuntimeException {

    public TransferStateException(String message) {
        super(message);
    }
}
