package io.github.rameshbabu.bankflow.common;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.util.Currency;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class MoneyTest {

    private static final Currency EUR = Currency.getInstance("EUR");
    private static final Currency JPY = Currency.getInstance("JPY");

    @Nested
    @DisplayName("creating money")
    class Creating {

        @ParameterizedTest
        @ValueSource(strings = {"10", "10.0", "10.00"})
        void normalizesToTheCurrencyScale(String amount) {
            assertThat(Money.usd(amount)).isEqualTo(Money.usd("10.00"));
            assertThat(Money.usd(amount).amount()).isEqualByComparingTo("10.00");
            assertThat(Money.usd(amount).amount().scale()).isEqualTo(2);
        }

        @Test
        void rejectsMoreDecimalPlacesThanTheCurrencyAllows() {
            assertThatThrownBy(() -> Money.usd("10.001"))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessageContaining("at most 2 decimal places");
        }

        @Test
        void respectsCurrenciesWithoutMinorUnits() {
            assertThat(Money.of("500", JPY).amount().scale()).isZero();
            assertThatThrownBy(() -> Money.of("500.5", JPY)).isInstanceOf(IllegalArgumentException.class);
        }

        @Test
        void rejectsNulls() {
            assertThatThrownBy(() -> new Money(null, Money.USD)).isInstanceOf(NullPointerException.class);
            assertThatThrownBy(() -> new Money(BigDecimal.ONE, null)).isInstanceOf(NullPointerException.class);
        }
    }

    @Nested
    @DisplayName("arithmetic")
    class Arithmetic {

        @Test
        void addsAndSubtracts() {
            Money balance = Money.usd("100.00");

            assertThat(balance.plus(Money.usd("25.50"))).isEqualTo(Money.usd("125.50"));
            assertThat(balance.minus(Money.usd("100.01"))).isEqualTo(Money.usd("-0.01"));
            assertThat(balance.negate()).isEqualTo(Money.usd("-100"));
        }

        @Test
        void neverMixesCurrencies() {
            assertThatThrownBy(() -> Money.usd("1").plus(Money.of("1", EUR)))
                    .isInstanceOf(CurrencyMismatchException.class)
                    .hasMessage("Currency mismatch: expected USD but got EUR");
            assertThatThrownBy(() -> Money.usd("1").compareTo(Money.of("1", EUR)))
                    .isInstanceOf(CurrencyMismatchException.class);
        }
    }

    @Nested
    @DisplayName("comparisons")
    class Comparisons {

        @Test
        void reportsSign() {
            assertThat(Money.usd("0.01").isPositive()).isTrue();
            assertThat(Money.usd("-0.01").isNegative()).isTrue();
            assertThat(Money.zero(Money.USD).isZero()).isTrue();
        }

        @Test
        void comparesAmounts() {
            assertThat(Money.usd("10.00").isGreaterThan(Money.usd("9.99"))).isTrue();
            assertThat(Money.usd("10").compareTo(Money.usd("10.00"))).isZero();
        }
    }

    @Test
    void printsAPlainAmountAndCurrencyCode() {
        assertThat(Money.usd("1234.5")).hasToString("1234.50 USD");
    }
}
