package se.cloudneutral.anomaly.it;

import javax.sql.DataSource;

import org.springframework.beans.factory.InitializingBean;
import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.jdbc.autoconfigure.DataSourceTransactionManagerAutoConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;

import se.cloudneutral.anomaly.config.DataSourceConfiguration;
import se.cloudneutral.anomaly.config.RepositoryConfiguration;
import se.cloudneutral.anomaly.runner.WorkloadRunner;
import se.cloudneutral.anomaly.util.AnsiConsole;

/**
 * The application's data source, repositories and workload runner, with the same transaction manager
 * Spring Boot creates for the shell (JdbcTransactionManager). No shell commands.
 */
@SpringBootConfiguration
@EnableConfigurationProperties
@ImportAutoConfiguration(DataSourceTransactionManagerAutoConfiguration.class)
@Import({DataSourceConfiguration.class, RepositoryConfiguration.class, WorkloadRunner.class, AnsiConsole.class})
public class ItConfiguration {
    public static final String IT_DATABASE = "anomaly_it";

    /**
     * Workloads truncate the account table: refuse to start against anything but the test database.
     */
    @Bean
    InitializingBean itDatabaseGuard(DataSource dataSource) {
        return () -> {
            String database = new JdbcTemplate(dataSource).queryForObject("SELECT current_database()", String.class);
            if (!IT_DATABASE.equals(database)) {
                throw new IllegalStateException("Integration tests must run against '%s', not '%s'"
                        .formatted(IT_DATABASE, database));
            }
        };
    }
}
