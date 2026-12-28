package io.github.rameshbabu.bankflow.transfer;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;

/**
 * Slice test for JPA repositories: starts only JPA, Flyway and the database, not the web layer.
 *
 * <p>Each test runs in a transaction that is rolled back afterwards. The schema comes from the
 * real Flyway migrations (without the local demo data), and Hibernate validates the entities
 * against it, so a mismatch between an entity and the SQL fails the build. The database is H2 in
 * PostgreSQL mode; the {@code *PostgresIT} classes repeat these tests on a real PostgreSQL.
 */
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
@DataJpaTest(properties = {
    "spring.datasource.url=jdbc:h2:mem:repository-test;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DEFAULT_NULL_ORDERING=HIGH",
    "spring.flyway.locations=classpath:db/migration"
})
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
public @interface RepositoryTest {}
