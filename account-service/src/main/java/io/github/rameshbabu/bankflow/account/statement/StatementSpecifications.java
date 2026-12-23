package io.github.rameshbabu.bankflow.account.statement;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.UUID;
import org.springframework.data.jpa.domain.Specification;

/**
 * The building blocks of a statement query. Each method is one condition; a filter the client
 * left out (null) becomes "no restriction", so any combination works without writing one
 * repository method per combination.
 */
final class StatementSpecifications {

    private StatementSpecifications() {}

    static Specification<StatementEntry> matching(UUID accountId, StatementQuery query) {
        return Specification.allOf(
                forAccount(accountId),
                bookedFrom(query.from()),
                bookedUntil(query.to()),
                ofType(query.type()),
                amountAtLeast(query.minAmount()),
                amountAtMost(query.maxAmount()));
    }

    static Specification<StatementEntry> forAccount(UUID accountId) {
        return (entry, query, cb) -> cb.equal(entry.get("account").get("id"), accountId);
    }

    static Specification<StatementEntry> bookedFrom(LocalDate day) {
        if (day == null) {
            return Specification.unrestricted();
        }
        return (entry, query, cb) -> cb.greaterThanOrEqualTo(
                entry.get("bookedAt"), day.atStartOfDay(ZoneOffset.UTC).toInstant());
    }

    /** Includes the whole day: everything before the next day starts. */
    static Specification<StatementEntry> bookedUntil(LocalDate day) {
        if (day == null) {
            return Specification.unrestricted();
        }
        return (entry, query, cb) -> cb.lessThan(
                entry.get("bookedAt"), day.plusDays(1).atStartOfDay(ZoneOffset.UTC).toInstant());
    }

    static Specification<StatementEntry> ofType(EntryType type) {
        if (type == null) {
            return Specification.unrestricted();
        }
        return (entry, query, cb) -> cb.equal(entry.get("type"), type);
    }

    static Specification<StatementEntry> amountAtLeast(BigDecimal min) {
        if (min == null) {
            return Specification.unrestricted();
        }
        return (entry, query, cb) -> cb.greaterThanOrEqualTo(entry.get("amount"), min);
    }

    static Specification<StatementEntry> amountAtMost(BigDecimal max) {
        if (max == null) {
            return Specification.unrestricted();
        }
        return (entry, query, cb) -> cb.lessThanOrEqualTo(entry.get("amount"), max);
    }
}
