package io.github.rameshbabu.bankflow.transfer.transfer;

import io.github.rameshbabu.bankflow.transfer.PostgresTest;

/** The same transfer tests on a real PostgreSQL, including the parallel requests. */
@PostgresTest
class TransferApiPostgresIT extends TransferApiTest {}
