package io.github.rameshbabu.bankflow.transfer.transfer;

import java.util.UUID;

/** The idempotency key already belongs to a different transfer, so this request cannot be a retry of it. */
public class IdempotencyKeyReusedException extends RuntimeException {

    public IdempotencyKeyReusedException(UUID idempotencyKey) {
        super("Idempotency key %s was already used for a different transfer".formatted(idempotencyKey));
    }
}
