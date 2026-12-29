package io.github.rameshbabu.bankflow.transfer.outbox;

import jakarta.persistence.LockModeType;
import jakarta.persistence.QueryHint;
import java.util.List;
import java.util.UUID;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.QueryHints;

interface OutboxEventRepository extends JpaRepository<OutboxEvent, UUID> {

    /** For the lock timeout: do not wait for locked rows but leave them out (SQL: {@code SKIP LOCKED}). */
    String SKIP_LOCKED = "-2";

    /**
     * The oldest waiting events, locked until the current transaction ends. Events that another instance of
     * this service is sending right now are left out.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @QueryHints(@QueryHint(name = "jakarta.persistence.lock.timeout", value = SKIP_LOCKED))
    List<OutboxEvent> findByPublishedAtIsNullOrderByCreatedAtAscIdAsc(Limit limit);
}
