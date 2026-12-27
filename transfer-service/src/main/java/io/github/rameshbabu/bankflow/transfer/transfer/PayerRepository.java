package io.github.rameshbabu.bankflow.transfer.transfer;

import jakarta.persistence.LockModeType;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;

interface PayerRepository extends JpaRepository<Payer, String> {

    /** Waits until no other transaction holds this row, then holds it until the current one ends. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<Payer> findByAccountNumber(String accountNumber);
}
