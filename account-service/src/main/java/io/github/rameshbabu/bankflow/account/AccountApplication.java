package io.github.rameshbabu.bankflow.account;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.resilience.annotation.EnableResilientMethods;

/** Entry point for the account-service. Customers, accounts, balances and the ledger. */
@SpringBootApplication
@EnableResilientMethods // turns on @Retryable
public class AccountApplication {

    public static void main(String[] args) {
        SpringApplication.run(AccountApplication.class, args);
    }
}
