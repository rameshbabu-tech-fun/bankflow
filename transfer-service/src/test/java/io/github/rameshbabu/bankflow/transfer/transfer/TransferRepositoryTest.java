package io.github.rameshbabu.bankflow.transfer.transfer;

import static io.github.rameshbabu.bankflow.common.Money.usd;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;

import io.github.rameshbabu.bankflow.transfer.RepositoryTest;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.jpa.test.autoconfigure.TestEntityManager;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.orm.ObjectOptimisticLockingFailureException;

@RepositoryTest
class TransferRepositoryTest {

    @Autowired
    private TransferRepository transfers;

    @Autowired
    private TestEntityManager em;

    @Autowired
    private JdbcTemplate jdbc;

    private static Transfer newTransfer(UUID idempotencyKey) {
        return Transfer.request(UUID.randomUUID(), idempotencyKey, "100000000001", "100000000002", usd("1234.56"), "Rent");
    }

    private Transfer savePending() {
        Transfer transfer = newTransfer(UUID.randomUUID());
        transfers.saveAndFlush(transfer);
        em.clear();
        return transfers.findById(transfer.getId()).orElseThrow();
    }

    @Test
    void savesAndLoadsAPendingTransfer() {
        Transfer loaded = savePending();

        assertThat(loaded.getFromAccountNumber()).isEqualTo("100000000001");
        assertThat(loaded.getToAccountNumber()).isEqualTo("100000000002");
        assertThat(loaded.getAmount()).isEqualTo(usd("1234.56"));
        assertThat(loaded.getDescription()).isEqualTo("Rent");
        assertThat(loaded.getStatus()).isEqualTo(TransferStatus.PENDING);
        assertThat(loaded.getCompletedAt()).isNull();
    }

    @Test
    void findsATransferByItsIdempotencyKey() {
        Transfer saved = savePending();

        assertThat(transfers.findByIdempotencyKey(saved.getIdempotencyKey())).contains(saved);
        assertThat(transfers.findByIdempotencyKey(UUID.randomUUID())).isEmpty();
    }

    @Test
    void anIdempotencyKeyCannotBeUsedForTwoTransfers() {
        UUID key = savePending().getIdempotencyKey();

        assertThatExceptionOfType(DataIntegrityViolationException.class)
                .isThrownBy(() -> transfers.saveAndFlush(newTransfer(key)))
                .withMessageContaining("uk_transfer_idempotency_key");
    }

    @Test
    void savesTheOutcome() {
        Transfer posted = savePending();
        posted.post();
        Transfer rejected = savePending();
        rejected.reject(RejectionReason.INSUFFICIENT_FUNDS);
        transfers.flush();
        em.clear();

        Transfer loadedPosted = transfers.findById(posted.getId()).orElseThrow();
        assertThat(loadedPosted.getStatus()).isEqualTo(TransferStatus.POSTED);
        assertThat(loadedPosted.getCompletedAt()).isNotNull();

        Transfer loadedRejected = transfers.findById(rejected.getId()).orElseThrow();
        assertThat(loadedRejected.getStatus()).isEqualTo(TransferStatus.REJECTED);
        assertThat(loadedRejected.getRejectionReason()).isEqualTo(RejectionReason.INSUFFICIENT_FUNDS);
    }

    @Test
    void aTransferCannotBeFinishedTwiceFromStaleCopies() {
        Transfer first = savePending();
        em.detach(first);
        Transfer second = transfers.findById(first.getId()).orElseThrow();

        second.post();
        transfers.saveAndFlush(second);

        // The first copy still looks pending, so only the version check can stop it.
        first.reject(RejectionReason.INSUFFICIENT_FUNDS);
        assertThatExceptionOfType(ObjectOptimisticLockingFailureException.class)
                .isThrownBy(() -> transfers.saveAndFlush(first));
    }

    /**
     * The database repeats the most important rules, in case something bypasses the Java code. Each change breaks
     * exactly one rule, because databases differ in which broken rule they report first.
     */
    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
        "amount = 0                                        | ck_transfer_amount",
        "to_account_number = from_account_number           | ck_transfer_accounts",
        "status = 'UNKNOWN', completed_at = created_at     | ck_transfer_status",
        "rejection_reason = 'INSUFFICIENT_FUNDS'           | ck_transfer_rejection",
        "status = 'POSTED'                                 | ck_transfer_completed",
    })
    void theDatabaseRefusesImpossibleTransfers(String change, String constraint) {
        savePending();

        assertThatExceptionOfType(DataIntegrityViolationException.class)
                .isThrownBy(() -> jdbc.update("UPDATE transfer SET " + change))
                .withMessageContainingAll(constraint);
    }
}
