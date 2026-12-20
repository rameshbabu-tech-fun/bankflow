package io.github.rameshbabu.bankflow.account.account;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface AccountRepository extends JpaRepository<Account, UUID> {

    Optional<Account> findByAccountNumber(String accountNumber);

    /** Loads the account together with its customer in one query (avoids a lazy-load later). */
    @EntityGraph(attributePaths = "customer")
    Optional<Account> findWithCustomerByAccountNumber(String accountNumber);

    List<Account> findByCustomerIdOrderByOpenedAtAsc(UUID customerId);

    List<Account> findByCustomerIdAndStatus(UUID customerId, AccountStatus status);

    boolean existsByAccountNumber(String accountNumber);

    /**
     * Total money a customer holds in one currency across accounts that are not closed.
     * Returns zero, not null, when the customer has no such accounts.
     */
    @Query("""
            select coalesce(sum(a.balance), 0)
            from Account a
            where a.customer.id = :customerId
              and a.currency = :currency
              and a.status <> io.github.rameshbabu.bankflow.account.account.AccountStatus.CLOSED
            """)
    BigDecimal totalBalance(@Param("customerId") UUID customerId, @Param("currency") java.util.Currency currency);
}
