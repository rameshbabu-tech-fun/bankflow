package io.github.rameshbabu.bankflow.account.account;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.RepeatedTest;

class AccountNumberGeneratorTest {

    private final AccountNumberGenerator generator = new AccountNumberGenerator();

    @RepeatedTest(20)
    void createsTwelveDigitNumbers() {
        assertThat(generator.next()).matches("[1-9]\\d{11}");
    }
}
