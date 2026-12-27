package io.github.rameshbabu.bankflow.transfer.transfer;

import static io.github.rameshbabu.bankflow.common.Money.usd;
import static org.assertj.core.api.Assertions.assertThat;

import io.github.rameshbabu.bankflow.common.Money;
import java.math.BigDecimal;
import java.util.Currency;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class DailyLimitsTest {

    private final DailyLimits limits = new DailyLimits(Map.of(Money.USD, new BigDecimal("100")));

    @ParameterizedTest
    @CsvSource({
        "0,     100,    true",
        "0,     100.01, false",
        "60,    40,     true",
        "60,    40.01,  false",
        "100,   0.01,   false"
    })
    void theLimitItselfIsStillAllowed(String sentToday, String amount, boolean allowed) {
        assertThat(limits.allows(usd(sentToday), usd(amount))).isEqualTo(allowed);
    }

    @Test
    void aCurrencyWithoutALimitCannotBeSent() {
        Currency yen = Currency.getInstance("JPY");

        assertThat(limits.allows(Money.zero(yen), Money.of("1", yen))).isFalse();
        assertThat(new DailyLimits(null).allows(usd("0"), usd("1"))).isFalse();
    }
}
