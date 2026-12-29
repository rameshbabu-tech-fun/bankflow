package io.github.rameshbabu.bankflow.transfer.outbox;

import io.github.rameshbabu.bankflow.transfer.PostgresTest;

/** The same outbox tests on a real PostgreSQL, whose SKIP LOCKED is the one that counts. */
@PostgresTest
class OutboxRelayPostgresIT extends OutboxRelayTest {}
