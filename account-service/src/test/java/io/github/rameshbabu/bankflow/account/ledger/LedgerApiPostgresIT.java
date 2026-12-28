package io.github.rameshbabu.bankflow.account.ledger;

import io.github.rameshbabu.bankflow.account.PostgresTest;

/** The same ledger tests on a real PostgreSQL, including the parallel transfers. */
@PostgresTest
class LedgerApiPostgresIT extends LedgerApiTest {}
