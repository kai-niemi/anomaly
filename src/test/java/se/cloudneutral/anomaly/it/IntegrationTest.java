package se.cloudneutral.anomaly.it;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.context.SpringBootTest;

/**
 * Marks an integration test that runs against the CockroachDB started by {@code scripts/docker-up.sh}.
 * <ul>
 *     <li>Tagged {@code integration}, so it only runs under {@code ./mvnw -Pit verify} (failsafe).</li>
 *     <li>Fails fast with a clear message if CockroachDB is not reachable ({@link InfrastructureCheckExtension}).</li>
 *     <li>Activates the {@code crdb} profile, but connects to the {@code anomaly_it} database, never {@code anomaly}.
 *     The connection is set here, not in a profile file: {@code config/application.yml} is imported, and imported
 *     files override profile files. {@link ItConfiguration} refuses to start against any other database.</li>
 *     <li>Another local database can be used with system properties, for example PostgreSQL:
 *     {@code -Danomaly.it.profile=psql -Danomaly.it.url=jdbc:postgresql://localhost:5432/anomaly_it -Danomaly.it.password=root}
 *     ({@code scripts/run-matrix.sh psql}).</li>
 *     <li>Starts only the data source, repositories and the workload runner: no shell.</li>
 * </ul>
 * Workloads truncate the {@code account} table, so tests in the same context must not share data.
 */
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
@Documented
@Tag("integration")
@ExtendWith(InfrastructureCheckExtension.class)
@SpringBootTest(classes = ItConfiguration.class, properties = {
        "spring.profiles.active=${anomaly.it.profile:crdb}",
        "spring.datasource.url=${anomaly.it.url:" + IntegrationTest.DEFAULT_URL + "}",
        "spring.datasource.username=${anomaly.it.user:root}",
        "spring.datasource.password=${anomaly.it.password:}"
})
public @interface IntegrationTest {
    String DEFAULT_URL = "jdbc:postgresql://localhost:26257/" + ItConfiguration.IT_DATABASE + "?sslmode=disable";
}
