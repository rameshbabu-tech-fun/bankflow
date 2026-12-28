package io.github.rameshbabu.bankflow.transfer;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.ActiveProfiles;

/** The service as it runs against a real database: with the "postgres" profile. */
@SpringBootTest
@ActiveProfiles("postgres")
@PostgresTest
class PostgresProfileIT {

    @Autowired
    private JdbcClient jdbc;

    @Test
    void startsOnPostgresqlWithAnEmptySchema() {
        assertThat(jdbc.sql("select version()").query(String.class).single()).startsWith("PostgreSQL");
        assertThat(jdbc.sql("select count(*) from transfer").query(Long.class).single()).isZero(); // no demo data
    }
}
