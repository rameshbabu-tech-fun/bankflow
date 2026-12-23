package io.github.rameshbabu.bankflow.account.statement;

import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

/** {@link JpaSpecificationExecutor} adds {@code findAll(specification, pageable)}. */
public interface StatementEntryRepository
        extends JpaRepository<StatementEntry, UUID>, JpaSpecificationExecutor<StatementEntry> {}
