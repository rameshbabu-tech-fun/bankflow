package io.github.rameshbabu.bankflow.account.customer;

import io.github.rameshbabu.bankflow.account.PostgresTest;
import io.github.rameshbabu.bankflow.account.RepositoryTest;

/** The same repository tests on a real PostgreSQL. */
@RepositoryTest
@PostgresTest
class CustomerRepositoryPostgresIT extends CustomerRepositoryTest {}
