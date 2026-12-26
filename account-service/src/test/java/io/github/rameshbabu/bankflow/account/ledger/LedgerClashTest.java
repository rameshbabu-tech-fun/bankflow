package io.github.rameshbabu.bankflow.account.ledger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;
import static org.mockito.Mockito.doAnswer;

import io.github.rameshbabu.bankflow.account.account.AccountRepository;
import io.github.rameshbabu.bankflow.common.Money;
import java.math.BigDecimal;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Forces the clashes that parallel requests only cause by luck: something else commits at an exact moment
 * inside a transfer. Real commits, so it has its own database. Each test starts from 100 USD in A and 50 in B.
 */
@SpringBootTest(properties =
        "spring.datasource.url=jdbc:h2:mem:ledger-clash-test;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DEFAULT_NULL_ORDERING=HIGH")
class LedgerClashTest {

    private static final String A = "100000000001";
    private static final String B = "100000000002";
    private static final LedgerTransferRequest WHOLE_BALANCE =
            new LedgerTransferRequest(A, B, new BigDecimal("100"), Money.USD, null);

    @Autowired
    private LedgerService service;

    @Autowired
    private JdbcClient jdbc;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @MockitoSpyBean
    private AccountRepository accounts;

    @MockitoSpyBean
    private LedgerTransactionRepository transactions;

    @BeforeEach
    void resetAccounts() {
        jdbc.sql("delete from statement_entry").update();
        jdbc.sql("delete from ledger_transaction").update();
        jdbc.sql("update account set balance = 100 where account_number = ?").param(A).update();
        jdbc.sql("update account set balance = 50 where account_number = ?").param(B).update();
    }

    @Test
    void aTransferThatLosesAClashIsTriedAgain() {
        AtomicInteger attempts = clashOnTheFirst(1);

        service.transfer(UUID.randomUUID(), WHOLE_BALANCE);

        assertThat(attempts).hasValue(2);
        assertThat(balance(A)).isEqualByComparingTo("0");
        assertThat(balance(B)).isEqualByComparingTo("150");
        assertThat(savedTransactions()).isEqualTo(1);
    }

    @Test
    void givesUpAfterFourRetriesAndChangesNothing() {
        AtomicInteger attempts = clashOnTheFirst(Integer.MAX_VALUE);

        assertThatExceptionOfType(OptimisticLockingFailureException.class)
                .isThrownBy(() -> service.transfer(UUID.randomUUID(), WHOLE_BALANCE));

        assertThat(attempts).hasValue(5);
        assertThat(balance(A)).isEqualByComparingTo("100");
        assertThat(savedTransactions()).isZero();
    }

    /** The twin commits after this request found the key unused, so only the unique constraint can stop it. */
    @Test
    void aTwinRequestThatCommitsFirstAnswersForBoth() {
        UUID key = UUID.randomUUID();
        AtomicInteger lookups = new AtomicInteger();
        AtomicReference<LedgerTransferResponse> twin = new AtomicReference<>();
        // (findAll does the lookup: Mockito cannot call the real method behind a repository interface.)
        doAnswer(call -> {
                    var found = transactions.findAll().stream()
                            .filter(saved -> saved.getIdempotencyKey().equals(key))
                            .findFirst();
                    if (lookups.incrementAndGet() == 1) {
                        inSeparateTransaction(() -> twin.set(service.transfer(key, WHOLE_BALANCE)));
                    }
                    return found;
                })
                .when(transactions)
                .findByIdempotencyKey(key);

        LedgerTransferResponse answer = service.transfer(key, WHOLE_BALANCE);

        assertThat(answer).isEqualTo(twin.get());
        assertThat(lookups).hasValue(3); // first try, the twin, the retry
        assertThat(balance(A)).isEqualByComparingTo("0");
        assertThat(balance(B)).isEqualByComparingTo("150");
        assertThat(savedTransactions()).isEqualTo(1);
    }

    /** Someone else updates A right after a transfer has loaded it. Returns the number of attempts so far. */
    private AtomicInteger clashOnTheFirst(int clashes) {
        AtomicInteger attempts = new AtomicInteger();
        doAnswer(call -> {
                    Object loaded = accounts.findWithCustomerByAccountNumber(A);
                    if (attempts.incrementAndGet() <= clashes) {
                        inSeparateTransaction(() -> jdbc.sql(
                                        "update account set version = version + 1 where account_number = ?")
                                .param(A)
                                .update());
                    }
                    return loaded;
                })
                .when(accounts)
                .findByAccountNumber(A);
        return attempts;
    }

    private void inSeparateTransaction(Runnable work) {
        TransactionTemplate separate = new TransactionTemplate(transactionManager);
        separate.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        separate.executeWithoutResult(tx -> work.run());
    }

    private BigDecimal balance(String number) {
        return jdbc.sql("select balance from account where account_number = ?")
                .param(number)
                .query(BigDecimal.class)
                .single();
    }

    private long savedTransactions() {
        return jdbc.sql("select count(*) from ledger_transaction").query(Long.class).single();
    }
}
