package se.cloudneutral.anomaly.it;

import java.math.BigDecimal;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

import javax.sql.DataSource;

import se.cloudneutral.anomaly.repository.SchemaRepository;

import static org.assertj.core.api.Assertions.assertThat;

@IntegrationTest
class SchemaRepositoryTest {
    @Autowired
    private SchemaRepository schemaRepository;

    @Autowired
    private DataSource dataSource;

    @Test
    void createsTheRequestedNumberOfAccounts() {
        // More than one id batch (512 ids, 1024 rows): a loader that repeats ids per batch stops at 1024 rows
        int numAccounts = 3_000;

        schemaRepository.createSchema();
        schemaRepository.createAccounts(new BigDecimal("500.00"), numAccounts, rows -> {
        });

        JdbcTemplate jdbcTemplate = new JdbcTemplate(dataSource);
        assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM account", Integer.class))
                .isEqualTo(numAccounts);
        assertThat(jdbcTemplate.queryForObject("SELECT count(DISTINCT id) FROM account", Integer.class))
                .isEqualTo(numAccounts / 2);
    }
}
