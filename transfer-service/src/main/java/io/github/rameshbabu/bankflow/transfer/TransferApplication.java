package io.github.rameshbabu.bankflow.transfer;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;
import org.springframework.resilience.annotation.EnableResilientMethods;

/** Entry point for the transfer-service. Money transfers between accounts, with limits and idempotency. */
@SpringBootApplication
@ConfigurationPropertiesScan
@EnableResilientMethods // turns on @Retryable
public class TransferApplication {

    public static void main(String[] args) {
        SpringApplication.run(TransferApplication.class, args);
    }
}
