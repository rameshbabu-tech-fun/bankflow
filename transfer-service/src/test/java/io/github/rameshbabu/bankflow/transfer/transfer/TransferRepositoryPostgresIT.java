package io.github.rameshbabu.bankflow.transfer.transfer;

import io.github.rameshbabu.bankflow.transfer.PostgresTest;
import io.github.rameshbabu.bankflow.transfer.RepositoryTest;

/** The same repository tests on a real PostgreSQL. */
@RepositoryTest
@PostgresTest
class TransferRepositoryPostgresIT extends TransferRepositoryTest {}
