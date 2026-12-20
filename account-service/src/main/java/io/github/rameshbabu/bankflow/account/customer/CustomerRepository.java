package io.github.rameshbabu.bankflow.account.customer;

import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface CustomerRepository extends JpaRepository<Customer, UUID> {

    Optional<Customer> findByEmail(String email);

    boolean existsByEmail(String email);

    /** Looks a customer up by email regardless of the letter case the caller typed. */
    default Optional<Customer> findByEmailIgnoringCase(String email) {
        return findByEmail(email.strip().toLowerCase(Locale.ROOT));
    }
}
