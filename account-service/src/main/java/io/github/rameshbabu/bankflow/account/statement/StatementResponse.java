package io.github.rameshbabu.bankflow.account.statement;

import io.github.rameshbabu.bankflow.account.account.Account;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.data.domain.Page;

/**
 * One page of an account's statement, newest entry first.
 *
 * <p>Our own record rather than Spring's {@code Page}, whose JSON is not a stable format.
 */
public record StatementResponse(
        String accountNumber,
        String currency,
        List<Entry> entries,
        int page,
        int size,
        long totalEntries,
        int totalPages) {

    /** @param transactionId the ledger transaction, the same on both accounts; null for older entries */
    public record Entry(
            UUID id,
            UUID transactionId,
            Instant bookedAt,
            EntryType type,
            BigDecimal amount,
            BigDecimal balanceAfter,
            String description) {

        static Entry from(StatementEntry entry) {
            return new Entry(
                    entry.getId(),
                    entry.getTransactionId(),
                    entry.getBookedAt(),
                    entry.getType(),
                    entry.getAmount().amount(),
                    entry.getBalanceAfter().amount(),
                    entry.getDescription());
        }
    }

    static StatementResponse from(Account account, Page<StatementEntry> page) {
        return new StatementResponse(
                account.getAccountNumber(),
                account.getCurrency().getCurrencyCode(),
                page.getContent().stream().map(Entry::from).toList(),
                page.getNumber(),
                page.getSize(),
                page.getTotalElements(),
                page.getTotalPages());
    }
}
