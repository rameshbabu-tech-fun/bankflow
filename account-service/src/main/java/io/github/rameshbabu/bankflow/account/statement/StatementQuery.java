package io.github.rameshbabu.bankflow.account.statement;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.PositiveOrZero;
import java.math.BigDecimal;
import java.time.LocalDate;
import org.springframework.format.annotation.DateTimeFormat;

/**
 * The query parameters of a statement request. All are optional.
 *
 * @param from first day to include (UTC)
 * @param to last day to include, the whole day (UTC)
 * @param page zero-based page number, 0 when left out
 * @param size entries per page, {@value #DEFAULT_SIZE} when left out
 */
public record StatementQuery(
        @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
        @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
        EntryType type,
        @PositiveOrZero @Digits(integer = 15, fraction = 4) BigDecimal minAmount,
        @PositiveOrZero @Digits(integer = 15, fraction = 4) BigDecimal maxAmount,
        @Min(0) @Max(100_000) Integer page,
        @Min(1) @Max(100) Integer size) {

    static final int DEFAULT_SIZE = 20;

    public StatementQuery {
        page = page == null ? 0 : page;
        size = size == null ? DEFAULT_SIZE : size;
    }

    /** The year limits keep dates inside what the database can store. */
    @AssertTrue(message = "from must not be after to, and years must be between 1900 and 9999")
    public boolean isDateRange() {
        return hasUsableYear(from) && hasUsableYear(to) && (from == null || to == null || !from.isAfter(to));
    }

    @AssertTrue(message = "minAmount must not be larger than maxAmount")
    public boolean isAmountRange() {
        return minAmount == null || maxAmount == null || minAmount.compareTo(maxAmount) <= 0;
    }

    private static boolean hasUsableYear(LocalDate day) {
        return day == null || (day.getYear() >= 1900 && day.getYear() <= 9999);
    }
}
