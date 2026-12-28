package io.github.rameshbabu.bankflow.account.account;

import io.github.rameshbabu.bankflow.account.PostgresTest;
import io.github.rameshbabu.bankflow.account.RepositoryTest;

/** The same repository tests on a real PostgreSQL. */
@RepositoryTest
@PostgresTest
class AccountRepositoryPostgresIT extends AccountRepositoryTest {}
