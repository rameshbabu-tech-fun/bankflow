package io.github.rameshbabu.bankflow.account.statement;

import io.github.rameshbabu.bankflow.account.account.Account;
import io.github.rameshbabu.bankflow.account.account.AccountNotFoundException;
import io.github.rameshbabu.bankflow.account.account.AccountRepository;
import io.github.rameshbabu.bankflow.web.Caller;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Reads account statements. Customers can read only those of their own accounts. */
@Service
@Transactional(readOnly = true)
public class StatementService {

    /** The id breaks ties, so an entry can never show up on two pages or on none. */
    private static final Sort NEWEST_FIRST = Sort.by("bookedAt", "id").descending();

    private final AccountRepository accounts;
    private final StatementEntryRepository entries;

    StatementService(AccountRepository accounts, StatementEntryRepository entries) {
        this.accounts = accounts;
        this.entries = entries;
    }

    public StatementResponse find(Caller caller, String accountNumber, StatementQuery query) {
        Account account = accounts.findByAccountNumber(accountNumber)
                .filter(found -> caller.mayAccess(found.getCustomer().getId()))
                .orElseThrow(() -> new AccountNotFoundException(accountNumber));
        return StatementResponse.from(
                account,
                entries.findAll(
                        StatementSpecifications.matching(account.getId(), query),
                        PageRequest.of(query.page(), query.size(), NEWEST_FIRST)));
    }
}
