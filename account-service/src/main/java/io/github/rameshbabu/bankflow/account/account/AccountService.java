package io.github.rameshbabu.bankflow.account.account;

import io.github.rameshbabu.bankflow.account.customer.Customer;
import io.github.rameshbabu.bankflow.account.customer.CustomerNotFoundException;
import io.github.rameshbabu.bankflow.account.customer.CustomerRepository;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The account use cases. Each public method is one transaction; the business rules themselves
 * live in {@link Account}.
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
    public AccountResponse open(OpenAccountRequest request) {
        Customer customer = customers
                .findById(request.customerId())
                .orElseThrow(() -> new CustomerNotFoundException(request.customerId()));
        Account account = Account.open(unusedAccountNumber(), customer, request.type(), request.currency());
        return AccountResponse.from(accounts.save(account));
    }

    public AccountResponse get(String accountNumber) {
        return AccountResponse.from(find(accountNumber));
    }

    public List<AccountResponse> listForCustomer(UUID customerId) {
        if (!customers.existsById(customerId)) {
            throw new CustomerNotFoundException(customerId);
        }
        return accounts.findByCustomerIdOrderByOpenedAtAsc(customerId).stream()
                .map(AccountResponse::from)
                .toList();
    }

    @Transactional
    public AccountResponse freeze(String accountNumber) {
        return change(accountNumber, Account::freeze);
    }

    @Transactional
    public AccountResponse unfreeze(String accountNumber) {
        return change(accountNumber, Account::unfreeze);
    }

    @Transactional
    public AccountResponse close(String accountNumber) {
        return change(accountNumber, Account::close);
    }

    /** No save() needed: Hibernate writes changes to a loaded entity when the transaction commits. */
    private AccountResponse change(String accountNumber, Consumer<Account> action) {
        Account account = find(accountNumber);
        action.accept(account);
        return AccountResponse.from(account);
    }

    private Account find(String accountNumber) {
        return accounts.findByAccountNumber(accountNumber)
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
