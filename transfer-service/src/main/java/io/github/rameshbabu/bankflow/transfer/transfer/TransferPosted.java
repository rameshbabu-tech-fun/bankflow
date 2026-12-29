package io.github.rameshbabu.bankflow.transfer.transfer;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/**
 * The event that tells other services that the money of a transfer has moved. They depend on these fields, so
 * fields may be added but not renamed or removed.
 */
record TransferPosted(
        UUID transferId,
        String fromAccountNumber,
        String toAccountNumber,
        BigDecimal amount,
        String currency,
        String description,
        Instant postedAt) {

    static final String TYPE = "TransferPosted";

    static TransferPosted from(Transfer transfer) {
        return new TransferPosted(
                transfer.getId(),
                transfer.getFromAccountNumber(),
                transfer.getToAccountNumber(),
                transfer.getAmount().amount(),
                transfer.getAmount().currency().getCurrencyCode(),
                transfer.getDescription(),
                transfer.getCompletedAt());
    }
}
