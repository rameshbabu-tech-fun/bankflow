package io.github.rameshbabu.bankflow.notification;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.testcontainers.DockerClientFactory;
import org.testcontainers.postgresql.PostgreSQLContainer;

/** Starts a new, empty PostgreSQL for each Spring test context and stops it with the context. */
@TestConfiguration(proxyBeanMethods = false)
public class PostgresContainer {

    /** {@code @ServiceConnection} points the datasource at the container, whatever URL the test has set. */
    @Bean
    @ServiceConnection
    PostgreSQLContainer postgres() {
        return new PostgreSQLContainer("postgres:18-alpine");
    }

    /** GitHub Actions sets {@code CI=true}. There the tests always run, so they can never be skipped unnoticed. */
    static boolean canRun() {
        return "true".equals(System.getenv("CI")) || DockerClientFactory.instance().isDockerAvailable();
    }
}
