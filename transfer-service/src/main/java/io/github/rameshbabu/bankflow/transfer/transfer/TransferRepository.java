package io.github.rameshbabu.bankflow.transfer.transfer;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Currency;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface TransferRepository extends JpaRepository<Transfer, UUID> {

    Optional<Transfer> findByIdempotencyKey(UUID idempotencyKey);

    /**
     * What an account sent in a period, from {@code start} up to but not including {@code end}. Pending
     * transfers count too, because their money may still move; rejected ones do not.
     */
    @Query("""
            select coalesce(sum(t.amount), 0) from Transfer t
            where t.fromAccountNumber = :accountNumber
              and t.currency = :currency
              and t.status <> TransferStatus.REJECTED
              and t.createdAt >= :start and t.createdAt < :end
            """)
    BigDecimal sumSent(String accountNumber, Currency currency, Instant start, Instant end);
}
