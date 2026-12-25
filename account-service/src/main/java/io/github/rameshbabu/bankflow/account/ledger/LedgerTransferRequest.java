package io.github.rameshbabu.bankflow.account.ledger;

import io.github.rameshbabu.bankflow.account.account.SpendableCurrency;
import io.github.rameshbabu.bankflow.common.Money;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.util.Currency;

/**
 * Body of {@code POST /api/v1/ledger/transfers}.
 *
 * @param description optional; shown on both statements
 */
public record LedgerTransferRequest(
        @NotNull @Pattern(regexp = "\\d{12}", message = "account number must be 12 digits") String fromAccountNumber,
        @NotNull @Pattern(regexp = "\\d{12}", message = "account number must be 12 digits") String toAccountNumber,
        @NotNull @Positive @Digits(integer = 15, fraction = 4) BigDecimal amount,
        @NotNull @SpendableCurrency Currency currency,
        @Size(max = LedgerTransaction.MAX_DESCRIPTION_LENGTH) String description) {

    @AssertTrue(message = "fromAccountNumber and toAccountNumber must be different")
    public boolean isDifferentAccounts() {
        return fromAccountNumber == null || !fromAccountNumber.equals(toAccountNumber);
    }

    /** For example, USD has cents but JPY has no decimals. */
    @AssertTrue(message = "amount has more decimal places than the currency allows")
    public boolean isAmountPrecision() {
        return amount == null
                || currency == null
                || currency.getDefaultFractionDigits() < 0 // reported by @SpendableCurrency
                || amount.stripTrailingZeros().scale() <= currency.getDefaultFractionDigits();
    }

    Money money() {
        return new Money(amount, currency);
    }
}
