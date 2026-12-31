package io.github.rameshbabu.bankflow.notification;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import org.junit.jupiter.api.condition.EnabledIf;
import org.springframework.context.annotation.Import;

/**
 * Runs a Spring test on a real PostgreSQL in Docker instead of H2.
 *
 * <p>The {@code *PostgresIT} classes extend the H2 tests, so the same tests run on both databases: on H2 in
 * seconds with {@code ./mvnw test}, and on PostgreSQL with {@code ./mvnw verify}. Without Docker they are
 * skipped, except on the CI server, where a missing Docker must fail the build.
 */
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
@Import(PostgresContainer.class)
@EnabledIf(
        value = "io.github.rameshbabu.bankflow.notification.PostgresContainer#canRun",
        disabledReason = "Docker is not running, so the PostgreSQL tests were skipped")
public @interface PostgresTest {}
