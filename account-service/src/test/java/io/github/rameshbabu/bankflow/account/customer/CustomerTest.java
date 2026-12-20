package io.github.rameshbabu.bankflow.account.customer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

import org.junit.jupiter.api.Test;

class CustomerTest {

    @Test
    void createsCustomerWithIdAndNormalizedEmail() {
        Customer customer = new Customer("  Ada ", "Lovelace", " Ada@Example.COM ");

        assertThat(customer.getId()).isNotNull();
        assertThat(customer.getFirstName()).isEqualTo("Ada");
        assertThat(customer.getEmail()).isEqualTo("ada@example.com");
        assertThat(customer.fullName()).isEqualTo("Ada Lovelace");
        assertThat(customer.getCreatedAt()).isNotNull();
    }

    @Test
    void rejectsBlankNamesAndInvalidEmail() {
        assertThatIllegalArgumentException().isThrownBy(() -> new Customer(" ", "Lovelace", "ada@example.com"));
        assertThatIllegalArgumentException().isThrownBy(() -> new Customer("Ada", null, "ada@example.com"));
        assertThatIllegalArgumentException().isThrownBy(() -> new Customer("Ada", "Lovelace", "not-an-email"));
    }

    @Test
    void equalityIsBasedOnId() {
        Customer a = new Customer("Ada", "Lovelace", "ada@example.com");
        Customer b = new Customer("Ada", "Lovelace", "ada@example.com");

        assertThat(a).isEqualTo(a).isNotEqualTo(b);
        assertThat(a.hashCode()).isEqualTo(a.getId().hashCode());
    }
}
