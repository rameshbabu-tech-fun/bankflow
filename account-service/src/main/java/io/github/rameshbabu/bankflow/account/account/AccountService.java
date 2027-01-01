package io.github.rameshbabu.bankflow.account.account;

import io.github.rameshbabu.bankflow.account.customer.Customer;
import io.github.rameshbabu.bankflow.account.customer.CustomerNotFoundException;
import io.github.rameshbabu.bankflow.account.customer.CustomerRepository;
import io.github.rameshbabu.bankflow.web.Caller;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The account use cases. Each public method is one transaction; the business rules themselves
 * live in {@link Account}.
 *
 * <p>Customers reach only their own data. What belongs to someone else is reported as "not found", exactly
 * like something that does not exist, so nobody can find out which account numbers are in use.
 */
@Service
@Transactional(readOnly = true)
public class AccountService {

    private final AccountRepository accounts;
    private final CustomerRepository customers;
    private final AccountNumberGenerator accountNumbers;

    AccountService(
            AccountRepository accounts, CustomerRepository customers, AccountNumberGenerator accountNumbers) {
        this.accounts = accounts;
        this.customers = customers;
        this.accountNumbers = accountNumbers;
    }

    @Transactional
    public AccountResponse open(Caller caller, OpenAccountRequest request) {
        Customer customer = customers
                .findById(request.customerId())
                .filter(found -> caller.mayAccess(found.getId()))
                .orElseThrow(() -> new CustomerNotFoundException(request.customerId()));
        Account account = Account.open(unusedAccountNumber(), customer, request.type(), request.currency());
        return AccountResponse.from(accounts.save(account));
    }

    public AccountResponse get(Caller caller, String accountNumber) {
        return AccountResponse.from(find(caller, accountNumber));
    }

    public List<AccountResponse> listForCustomer(Caller caller, UUID customerId) {
        if (!caller.mayAccess(customerId) || !customers.existsById(customerId)) {
            throw new CustomerNotFoundException(customerId);
        }
        return accounts.findByCustomerIdOrderByOpenedAtAsc(customerId).stream()
                .map(AccountResponse::from)
                .toList();
    }

    @Transactional
    public AccountResponse freeze(Caller caller, String accountNumber) {
        return change(caller, accountNumber, Account::freeze);
    }

    @Transactional
    public AccountResponse unfreeze(Caller caller, String accountNumber) {
        return change(caller, accountNumber, Account::unfreeze);
    }

    @Transactional
    public AccountResponse close(Caller caller, String accountNumber) {
        return change(caller, accountNumber, Account::close);
    }

    /** No save() needed: Hibernate writes changes to a loaded entity when the transaction commits. */
    private AccountResponse change(Caller caller, String accountNumber, Consumer<Account> action) {
        Account account = find(caller, accountNumber);
        action.accept(account);
        return AccountResponse.from(account);
    }

    private Account find(Caller caller, String accountNumber) {
        return accounts.findByAccountNumber(accountNumber)
                .filter(account -> caller.mayAccess(account.getCustomer().getId()))
                .orElseThrow(() -> new AccountNotFoundException(accountNumber));
    }

    /** A clash is very unlikely; the unique constraint still guards against two at the same instant. */
    private String unusedAccountNumber() {
        String number = accountNumbers.next();
        while (accounts.existsByAccountNumber(number)) {
            number = accountNumbers.next();
        }
        return number;
    }
}
