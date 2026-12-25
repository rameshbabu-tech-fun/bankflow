package io.github.rameshbabu.bankflow.account.ledger;

import io.github.rameshbabu.bankflow.account.account.Account;
import io.github.rameshbabu.bankflow.account.account.AccountNotFoundException;
import io.github.rameshbabu.bankflow.account.account.AccountRepository;
import io.github.rameshbabu.bankflow.account.statement.StatementEntryRepository;
import java.time.Instant;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Moves money between accounts.
 *
 * <p>Both balances, the transaction and its two entries are saved together or not at all. If another
 * request changes one of the accounts at the same moment, {@code @Version} makes the later one fail.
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

    @Transactional
    public LedgerTransferResponse transfer(LedgerTransferRequest request) {
        Account from = find(request.fromAccountNumber());
        Account to = find(request.toAccountNumber());

        // Take the time after loading the accounts, so an account's entries sort in the order they happened.
        LedgerTransaction transaction = new LedgerTransaction(request.description(), Instant.now());
        var bothSides = transaction.move(from, to, request.money());
        transactions.save(transaction);
        entries.saveAll(bothSides);
        return LedgerTransferResponse.from(transaction, request);
    }

    private Account find(String accountNumber) {
        return accounts.findByAccountNumber(accountNumber)
                .orElseThrow(() -> new AccountNotFoundException(accountNumber));
    }
}
