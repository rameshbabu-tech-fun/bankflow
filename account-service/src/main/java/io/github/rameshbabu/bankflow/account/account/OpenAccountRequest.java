package io.github.rameshbabu.bankflow.account.account;

import io.github.rameshbabu.bankflow.web.SpendableCurrency;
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
        @NotNull UUID customerId, @NotNull AccountType type, @NotNull @SpendableCurrency Currency currency) {}
