package io.github.rameshbabu.bankflow.account.ledger;

import io.github.rameshbabu.bankflow.common.Money;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/**
 * A completed transfer. Both statements show the same {@code transactionId}.
 *
 * <p>Balances are left out on purpose: whoever pays must not learn the receiver's balance.
 */
public record LedgerTransferResponse(
        UUID transactionId,
        String fromAccountNumber,
        String toAccountNumber,
        BigDecimal amount,
        String currency,
        String description,
        Instant bookedAt) {

    static LedgerTransferResponse from(LedgerTransaction transaction, LedgerTransferRequest request) {
        Money money = request.money();
        return new LedgerTransferResponse(
                transaction.getId(),
                request.fromAccountNumber(),
                request.toAccountNumber(),
                money.amount(),
                money.currency().getCurrencyCode(),
                transaction.getDescription(),
                transaction.getBookedAt());
    }
}
