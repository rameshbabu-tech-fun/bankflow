package io.github.rameshbabu.bankflow.account.ledger;

import io.github.rameshbabu.bankflow.account.account.Account;
import io.github.rameshbabu.bankflow.account.account.AccountNotFoundException;
import io.github.rameshbabu.bankflow.account.account.AccountRepository;
import io.github.rameshbabu.bankflow.account.statement.StatementEntryRepository;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Optional;
import java.util.UUID;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.resilience.annotation.Retryable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Moves money between accounts.
 *
 * <p>Both balances, the transaction and its two entries are saved together or not at all. If another
 * request changes one of the accounts at the same moment, {@code @Version} makes the later one fail, and
 * it is tried again with the new balances.
 */
@Service
public class LedgerService {

    private final AccountRepository accounts;
    private final LedgerTransactionRepository transactions;
    private final StatementEntryRepository entries;

    LedgerService(
            AccountRepository accounts, LedgerTransactionRepository transactions, StatementEntryRepository entries) {
        this.accounts = accounts;
        this.transactions = transactions;
        this.entries = entries;
    }

    /**
     * Moves the money, or returns the first result if this key has already moved it.
     *
     * <p>Only a completed transfer uses up its key. A refused one saved nothing, so the same key may be
     * tried again, for example after a deposit.
     *
     * <p>Each retry is a new transaction, because the retry wraps {@code @Transactional}. Two failures are
     * worth one: another request changed an account first, or the same request sent twice at once lost the
     * race for the unique key. In the second case the retry finds the winner's transaction and returns it.
     */
    @Retryable(
            includes = {OptimisticLockingFailureException.class, DataIntegrityViolationException.class},
            maxRetries = 4,
            delay = 20,
            multiplier = 2,
            jitter = 10)
    @Transactional
    public LedgerTransferResponse transfer(UUID idempotencyKey, LedgerTransferRequest request) {
        Account from = find(request.fromAccountNumber());
        Account to = find(request.toAccountNumber());

        // Look for the key after loading the accounts. The other way round, a twin request could finish in
        // between, and this one would see the reduced balance and wrongly answer "insufficient funds".
        Optional<LedgerTransaction> earlier = transactions.findByIdempotencyKey(idempotencyKey);
        if (earlier.isPresent()) {
            return replay(earlier.get(), from, to, request);
        }

        // Take the time after loading the accounts, so an account's entries sort in the order they happened.
        // The database keeps microseconds; cutting the rest off here makes a replayed answer identical.
        Instant now = Instant.now().truncatedTo(ChronoUnit.MICROS);
        LedgerTransaction transaction = new LedgerTransaction(idempotencyKey, request.description(), now);
        var bothSides = transaction.move(from, to, request.money());
        transactions.save(transaction);
        entries.saveAll(bothSides);
        return LedgerTransferResponse.from(transaction, request);
    }

    private LedgerTransferResponse replay(
            LedgerTransaction earlier, Account from, Account to, LedgerTransferRequest request) {
        var bothSides = entries.findByTransactionId(earlier.getId());
        if (!earlier.matches(bothSides, from, to, request.money(), request.description())) {
            throw new IdempotencyKeyReusedException(earlier.getIdempotencyKey());
        }
        return LedgerTransferResponse.from(earlier, request);
    }

    private Account find(String accountNumber) {
        return accounts.findByAccountNumber(accountNumber)
                .orElseThrow(() -> new AccountNotFoundException(accountNumber));
    }
}
