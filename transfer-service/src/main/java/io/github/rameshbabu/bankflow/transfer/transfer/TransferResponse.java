package io.github.rameshbabu.bankflow.transfer.transfer;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/**
 * A transfer as the API shows it.
 *
 * @param rejectionReason null unless the status is REJECTED
 * @param completedAt null while the status is PENDING
 */
public record TransferResponse(
        UUID id,
        String fromAccountNumber,
        String toAccountNumber,
        BigDecimal amount,
        String currency,
        String description,
        TransferStatus status,
        RejectionReason rejectionReason,
        Instant createdAt,
        Instant completedAt) {

    static TransferResponse from(Transfer transfer) {
        return new TransferResponse(
                transfer.getId(),
                transfer.getFromAccountNumber(),
                transfer.getToAccountNumber(),
                transfer.getAmount().amount(),
                transfer.getAmount().currency().getCurrencyCode(),
                transfer.getDescription(),
                transfer.getStatus(),
                transfer.getRejectionReason(),
                transfer.getCreatedAt(),
                transfer.getCompletedAt());
    }
}
