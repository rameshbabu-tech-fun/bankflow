package io.github.rameshbabu.bankflow.transfer.transfer;

import java.util.UUID;

public class TransferNotFoundException extends RuntimeException {

    public TransferNotFoundException(UUID id) {
        super("Transfer %s was not found".formatted(id));
    }
}
