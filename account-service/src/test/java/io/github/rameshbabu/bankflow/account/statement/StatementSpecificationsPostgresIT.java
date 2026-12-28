package io.github.rameshbabu.bankflow.account.statement;

import io.github.rameshbabu.bankflow.account.PostgresTest;
import io.github.rameshbabu.bankflow.account.RepositoryTest;

/** The same filter tests on a real PostgreSQL. */
@RepositoryTest
@PostgresTest
class StatementSpecificationsPostgresIT extends StatementSpecificationsTest {}
