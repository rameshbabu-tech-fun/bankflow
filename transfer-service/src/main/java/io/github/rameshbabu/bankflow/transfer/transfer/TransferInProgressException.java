package io.github.rameshbabu.bankflow.transfer.transfer;

import java.util.UUID;

/** An earlier copy of this request may still be moving the money, so this one must not try as well. */
public class TransferInProgressException extends RuntimeException {

    public TransferInProgressException(UUID id) {
        super("Transfer %s is still being processed. Send the same request again shortly.".formatted(id));
    }
}
