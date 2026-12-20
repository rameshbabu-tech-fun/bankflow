package io.github.rameshbabu.bankflow.account.customer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;

import io.github.rameshbabu.bankflow.account.RepositoryTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.jpa.test.autoconfigure.TestEntityManager;
import org.springframework.dao.DataIntegrityViolationException;

@RepositoryTest
class CustomerRepositoryTest {

    @Autowired
    private CustomerRepository customers;

    @Autowired
    private TestEntityManager em;

    @Test
    void savesAndLoadsACustomer() {
        Customer saved = customers.saveAndFlush(new Customer("Ada", "Lovelace", "ada@example.com"));
        em.clear(); // force a real read from the database, not the first-level cache

        Customer loaded = customers.findById(saved.getId()).orElseThrow();

        assertThat(loaded).isEqualTo(saved).isNotSameAs(saved);
        assertThat(loaded.fullName()).isEqualTo("Ada Lovelace");
        assertThat(loaded.getVersion()).isZero();
    }

    @Test
    void findsByEmailIgnoringCase() {
        customers.saveAndFlush(new Customer("Ada", "Lovelace", "ada@example.com"));

        assertThat(customers.findByEmailIgnoringCase("  ADA@example.com ")).isPresent();
        assertThat(customers.existsByEmail("ada@example.com")).isTrue();
        assertThat(customers.existsByEmail("nobody@example.com")).isFalse();
    }

    @Test
    void emailMustBeUnique() {
        customers.saveAndFlush(new Customer("Ada", "Lovelace", "ada@example.com"));

        assertThatExceptionOfType(DataIntegrityViolationException.class)
                .isThrownBy(() -> customers.saveAndFlush(new Customer("Other", "Person", "ADA@example.com")));
    }
}
