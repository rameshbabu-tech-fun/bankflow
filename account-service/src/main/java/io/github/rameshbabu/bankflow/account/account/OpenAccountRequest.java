package io.github.rameshbabu.bankflow.account.account;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotNull;
import java.util.Currency;
import java.util.UUID;

/**
 * Body of {@code POST /api/v1/accounts}.
 *
 * <p>There is no balance field on purpose: an account always opens at zero, and money only
 * arrives through a deposit or transfer.
 */
public record OpenAccountRequest(
        @NotNull UUID customerId, @NotNull AccountType type, @NotNull Currency currency) {

    /** ISO 4217 also lists codes that are not spendable money, such as XAU (gold) and XXX (none). */
    @AssertTrue(message = "currency must be a real currency")
    boolean isCurrencySpendable() {
        return currency == null || currency.getDefaultFractionDigits() >= 0;
    }
}
