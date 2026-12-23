package se.cloudneutral.anomaly.it;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.stream.Stream;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;

import se.cloudneutral.anomaly.model.IsolationLevel;
import se.cloudneutral.anomaly.model.LockType;
import se.cloudneutral.anomaly.model.Settings;
import se.cloudneutral.anomaly.repository.AccountRepository;
import se.cloudneutral.anomaly.runner.Metrics;
import se.cloudneutral.anomaly.runner.WorkloadRunner;
import se.cloudneutral.anomaly.util.AnsiConsole;
import se.cloudneutral.anomaly.util.Percentiles;
import se.cloudneutral.anomaly.workload.AbstractAnomalyWorkload;
import se.cloudneutral.anomaly.workload.AnomalyWorkload;
import se.cloudneutral.anomaly.workload.LostUpdate;
import se.cloudneutral.anomaly.workload.NonRepeatableRead;
import se.cloudneutral.anomaly.workload.PhantomRead;
import se.cloudneutral.anomaly.workload.ReadSkew;
import se.cloudneutral.anomaly.workload.Verification;
import se.cloudneutral.anomaly.workload.WorkloadBuilder;
import se.cloudneutral.anomaly.workload.WriteSkew;

import static org.assertj.core.api.Assertions.assertThat;
import static se.cloudneutral.anomaly.it.AnomalyMatrixTest.Expect.ANOMALY;
import static se.cloudneutral.anomaly.it.AnomalyMatrixTest.Expect.PREVENTED;
import static se.cloudneutral.anomaly.model.IsolationLevel.read_committed;
import static se.cloudneutral.anomaly.model.IsolationLevel.repeatable_read;
import static se.cloudneutral.anomaly.model.IsolationLevel.serializable;
import static se.cloudneutral.anomaly.model.LockType.compare_and_set;
import static se.cloudneutral.anomaly.model.LockType.for_share;
import static se.cloudneutral.anomaly.model.LockType.for_update;
import static se.cloudneutral.anomaly.model.LockType.none;

/**
 * The README's claims per workload, isolation level and lock type, run against CockroachDB (or the
 * database given by {@code anomaly.it.*}, see {@link IntegrationTest}). Results: target/anomaly-matrix-{profile}.md.
 * <ul>
 *     <li>{@code ANOMALY}: the anomaly must be observed in at least one of {@value #ATTEMPTS} runs.
 *     Anomalies need a race, so one clean run proves nothing.</li>
 *     <li>{@code PREVENTED}: no anomaly with retries off, and at least {@value #MIN_COMMIT_PERCENT}% of the
 *     transactions must commit, so a run where nearly everything failed can't pass. Many cells prevent the
 *     anomaly by aborting the losing transaction (CAS conflicts, 40001 under snapshot isolation), so most
 *     transactions may fail.</li>
 * </ul>
 * FOR SHARE is left out where it deadlocks on nearly every conflict (P4, A5b); the README says so.
 */
@IntegrationTest
class AnomalyMatrixTest {
    enum Expect {
        ANOMALY, PREVENTED
    }

    // Write skew under snapshot isolation needs a tight race: on CockroachDB 26.4 it took 2 runs
    private static final int ATTEMPTS = 5;

    private static final int SELECTION = 10;

    private static final int WORKERS = 16;

    private static final int ITERATIONS = 1_000;

    // P2 with compare_and_set commits about 10%: readers abort whenever a writer bumps a version during
    // their 100 reads
    private static final int MIN_COMMIT_PERCENT = 5;

    @Autowired
    private WorkloadRunner workloadRunner;

    @Autowired
    private AccountRepository accountRepository;

    @Autowired
    private AnsiConsole console;

    private static Arguments cell(Class<? extends AbstractAnomalyWorkload> workloadType,
                                  IsolationLevel isolationLevel, LockType lockType, Expect expect) {
        return cell(workloadType, isolationLevel, lockType, expect, SELECTION, WORKERS, ITERATIONS);
    }

    private static Arguments cell(Class<? extends AbstractAnomalyWorkload> workloadType,
                                  IsolationLevel isolationLevel, LockType lockType, Expect expect,
                                  int selection, int workers, int iterations) {
        return Arguments.of(workloadType, isolationLevel, lockType, expect, selection, workers, iterations);
    }

    static Stream<Arguments> matrix() {
        return Stream.of(
                // P2 non-repeatable read
                cell(NonRepeatableRead.class, read_committed, none, ANOMALY),
                cell(NonRepeatableRead.class, read_committed, for_share, PREVENTED),
                cell(NonRepeatableRead.class, read_committed, for_update, PREVENTED),
                cell(NonRepeatableRead.class, read_committed, compare_and_set, PREVENTED),
                cell(NonRepeatableRead.class, repeatable_read, none, PREVENTED),
                cell(NonRepeatableRead.class, serializable, none, PREVENTED),
                // P3 phantom read
                cell(PhantomRead.class, read_committed, none, ANOMALY),
                cell(PhantomRead.class, read_committed, for_update, ANOMALY),
                cell(PhantomRead.class, read_committed, for_share, ANOMALY),
                cell(PhantomRead.class, repeatable_read, none, PREVENTED),
                cell(PhantomRead.class, serializable, none, PREVENTED),
                // P4 lost update
                cell(LostUpdate.class, read_committed, none, ANOMALY),
                cell(LostUpdate.class, read_committed, for_update, PREVENTED),
                cell(LostUpdate.class, read_committed, compare_and_set, PREVENTED),
                cell(LostUpdate.class, repeatable_read, none, PREVENTED),
                cell(LostUpdate.class, serializable, none, PREVENTED),
                // A5A read skew
                cell(ReadSkew.class, read_committed, none, ANOMALY),
                cell(ReadSkew.class, read_committed, for_share, PREVENTED),
                cell(ReadSkew.class, read_committed, for_update, PREVENTED),
                cell(ReadSkew.class, read_committed, compare_and_set, PREVENTED),
                cell(ReadSkew.class, repeatable_read, none, PREVENTED),
                cell(ReadSkew.class, serializable, none, PREVENTED),
                // A5B write skew (snapshot isolation allows it)
                cell(WriteSkew.class, read_committed, none, ANOMALY),
                // Each tuple can race only in its last few withdrawals, before it runs dry: more tuples give
                // more chances. With 10 tuples PostgreSQL showed it in 0 of 4 runs, with 50 in 3 of 4.
                cell(WriteSkew.class, repeatable_read, none, ANOMALY, 50, 32, 3_000),
                cell(WriteSkew.class, read_committed, for_update, PREVENTED),
                cell(WriteSkew.class, read_committed, compare_and_set, PREVENTED),
                cell(WriteSkew.class, serializable, none, PREVENTED)
        );
    }

    private static final List<String> RESULTS = Collections.synchronizedList(new ArrayList<>());

    /**
     * Writes target/anomaly-matrix-{profile}.md: one row per cell, the last run of each.
     */
    @AfterAll
    static void writeResults() throws IOException {
        String profile = System.getProperty("anomaly.it.profile", "crdb");
        List<String> lines = new ArrayList<>();
        lines.add("| Workload | Isolation | Lock | Expect | Anomalies | Runs | Commits | Fails | Retries | p99 ms | Summary |");
        lines.add("|---|---|---|---|---|---|---|---|---|---|---|");
        lines.addAll(RESULTS);
        Path file = Path.of("target", "anomaly-matrix-%s.md".formatted(profile));
        Files.createDirectories(file.getParent());
        Files.write(file, lines);
    }

    @ParameterizedTest(name = "{0} {1} {2} -> {3} (selection {4}, workers {5}, {6} transactions)")
    @MethodSource("matrix")
    void outcomeMatchesTheReadme(Class<? extends AbstractAnomalyWorkload> workloadType,
                                 IsolationLevel isolationLevel,
                                 LockType lockType,
                                 Expect expect,
                                 int selection,
                                 int workers,
                                 int iterations) {
        if (expect == ANOMALY) {
            Outcome last = null;
            for (int attempt = 1; attempt <= ATTEMPTS; attempt++) {
                last = run(workloadType, settings(isolationLevel, lockType, false, selection, workers, iterations));
                if (last.verification().anomalyObserved()) {
                    record(workloadType, isolationLevel, lockType, expect, attempt, last);
                    return;
                }
            }
            record(workloadType, isolationLevel, lockType, expect, ATTEMPTS, last);
            throw new AssertionError("No anomaly in %d runs, last: %s"
                    .formatted(ATTEMPTS, last.verification().summary()));
        }

        Outcome outcome = run(workloadType, settings(isolationLevel, lockType, true, selection, workers, iterations));
        record(workloadType, isolationLevel, lockType, expect, 1, outcome);
        assertThat(outcome.verification().anomalyObserved())
                .as(outcome.verification().summary())
                .isFalse();
        assertThat(outcome.metrics().getCommits())
                .as("commits (%d failed)", outcome.metrics().getErrors())
                .isGreaterThanOrEqualTo(iterations * MIN_COMMIT_PERCENT / 100);
    }

    private static Settings settings(IsolationLevel isolationLevel, LockType lockType, boolean skipRetry,
                                     int selection, int workers, int iterations) {
        return new Settings()
                .setIsolationLevel(isolationLevel)
                .setLockType(lockType)
                .setSkipRetry(skipRetry)
                .setNumAccounts(1_000)
                .setSelection(selection)
                .setIterations(iterations)
                .setWorkers(workers);
    }

    private record Outcome(Metrics metrics, Verification verification) {
    }

    private static void record(Class<?> workloadType, IsolationLevel isolationLevel, LockType lockType,
                               Expect expect, int runs, Outcome outcome) {
        List<Double> millis = outcome.metrics().getDurations().stream()
                .mapToDouble(Duration::toMillis)
                .sorted()
                .boxed()
                .toList();
        RESULTS.add("| %s | %s | %s | %s | %d | %d | %d | %d | %d | %.0f | %s |".formatted(
                workloadType.getSimpleName(), isolationLevel, lockType, expect,
                outcome.verification().anomalies(), runs,
                outcome.metrics().getCommits(), outcome.metrics().getErrors(), outcome.metrics().getRetries(),
                millis.isEmpty() ? 0 : Percentiles.calculate(millis, .99),
                outcome.verification().summary()));
    }

    private Outcome run(Class<? extends AbstractAnomalyWorkload> workloadType, Settings settings) {
        AnomalyWorkload workload = WorkloadBuilder.builder(workloadType)
                .withSettings(settings)
                .withAccountRepository(accountRepository)
                .build();
        workloadRunner.prepareWorkload(workload, settings);
        Metrics metrics = workloadRunner.executeAndWait(workload, settings);
        return new Outcome(metrics, workload.verify(console));
    }
}
