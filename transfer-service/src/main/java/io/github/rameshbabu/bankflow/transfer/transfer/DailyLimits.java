package io.github.rameshbabu.bankflow.transfer.transfer;

import io.github.rameshbabu.bankflow.common.Money;
import java.math.BigDecimal;
import java.util.Currency;
import java.util.Map;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * How much one account may send per day (UTC), for each currency. Set in {@code application.yml}.
 *
 * <p>A currency without a limit cannot be sent at all: a forgotten setting must not mean "unlimited".
 */
@ConfigurationProperties("bankflow.transfers")
public record DailyLimits(Map<Currency, BigDecimal> dailyLimits) {

    public DailyLimits {
        dailyLimits = dailyLimits == null ? Map.of() : Map.copyOf(dailyLimits);
    }

    /** @param sentToday what the account has already sent, without this amount */
    boolean allows(Money sentToday, Money amount) {
        BigDecimal limit = dailyLimits.getOrDefault(amount.currency(), BigDecimal.ZERO);
        return sentToday.plus(amount).amount().compareTo(limit) <= 0;
    }
}
