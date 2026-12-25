package io.github.rameshbabu.bankflow.transfer.transfer;

/** Where a transfer is in its life: PENDING, then either POSTED or REJECTED, which are both final. */
public enum TransferStatus {
    /** Accepted, but no money has moved yet. */
    PENDING,
    /** The money has moved. */
    POSTED,
    /** The transfer was refused and no money moved. */
    REJECTED
}
