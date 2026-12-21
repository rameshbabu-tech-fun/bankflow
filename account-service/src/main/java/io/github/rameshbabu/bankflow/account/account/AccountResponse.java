package io.github.rameshbabu.bankflow.account.account;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/**
 * An account as the API shows it.
 *
 * <p>Separate from the {@link Account} entity so that internal fields (database id, version)
 * stay private and the table can change without breaking clients.
 */
public record AccountResponse(
        String accountNumber,
        UUID customerId,
        AccountType type,
        AccountStatus status,
        BigDecimal balance,
        String currency,
        Instant openedAt) {

    static AccountResponse from(Account account) {
        return new AccountResponse(
                account.getAccountNumber(),
                account.getCustomer().getId(),
                account.getType(),
                account.getStatus(),
                account.getBalance().amount(),
                account.getCurrency().getCurrencyCode(),
                account.getOpenedAt());
    }
}
