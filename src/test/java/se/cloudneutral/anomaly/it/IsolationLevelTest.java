package se.cloudneutral.anomaly.it;

import javax.sql.DataSource;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;

import se.cloudneutral.anomaly.model.IsolationLevel;
import se.cloudneutral.anomaly.transaction.NonRetryableTransactionWrapper;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * CockroachDB runs READ COMMITTED and REPEATABLE READ as SERIALIZABLE, without an error, unless the
 * cluster settings in scripts/cockroach/init.sql are on. Every "no anomaly" result depends on this.
 */
@IntegrationTest
class IsolationLevelTest {
    @Autowired
    private PlatformTransactionManager transactionManager;

    @Autowired
    private DataSource dataSource;

    @ParameterizedTest
    @EnumSource(IsolationLevel.class)
    void transactionsRunAtTheRequestedIsolationLevel(IsolationLevel isolationLevel) {
        JdbcTemplate jdbcTemplate = new JdbcTemplate(dataSource);

        String actual = new NonRetryableTransactionWrapper(transactionManager)
                .setIsolationLevel(isolationLevel)
                .execute(status -> jdbcTemplate.queryForObject("SHOW transaction_isolation", String.class),
                        durations -> {
                        });

        assertThat(actual).isEqualTo(isolationLevel.name().replace('_', ' '));
    }
}
