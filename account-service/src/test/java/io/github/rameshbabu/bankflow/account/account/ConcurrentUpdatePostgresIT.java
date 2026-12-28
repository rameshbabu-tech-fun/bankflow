package io.github.rameshbabu.bankflow.account.account;

import io.github.rameshbabu.bankflow.account.PostgresTest;

/** The same clash of two updates on a real PostgreSQL. */
@PostgresTest
class ConcurrentUpdatePostgresIT extends ConcurrentUpdateTest {}
