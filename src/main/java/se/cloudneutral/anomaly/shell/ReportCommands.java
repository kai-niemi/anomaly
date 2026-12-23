package se.cloudneutral.anomaly.shell;

import java.time.Duration;
import java.util.DoubleSummaryStatistics;
import java.util.List;

import javax.sql.DataSource;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Bean;
import org.springframework.context.event.EventListener;
import org.springframework.shell.core.command.annotation.Command;
import org.springframework.shell.core.command.annotation.CommandGroup;
import org.springframework.shell.core.command.availability.Availability;
import org.springframework.shell.core.command.availability.AvailabilityProvider;
import org.springframework.util.Assert;

import se.cloudneutral.anomaly.model.Settings;
import se.cloudneutral.anomaly.repository.SchemaRepository;
import se.cloudneutral.anomaly.runner.Metrics;
import se.cloudneutral.anomaly.runner.ReportEvent;
import se.cloudneutral.anomaly.util.AnsiConsole;
import se.cloudneutral.anomaly.util.AsciiArt;
import se.cloudneutral.anomaly.util.DatabaseInfo;
import se.cloudneutral.anomaly.util.Percentiles;
import se.cloudneutral.anomaly.workload.AnomalyWorkload;
import se.cloudneutral.anomaly.workload.Verification;

@CommandGroup(name = Constants.REPORT_COMMANDS)
public class ReportCommands {
    @Autowired
    private SchemaRepository schemaRepository;

    @Autowired
    private DataSource dataSource;

    @Autowired
    private AnsiConsole console;

    private volatile ReportEvent reportEvent;

    @EventListener
    public void handle(ReportEvent event) {
        this.reportEvent = event;
        printReport();
    }

    public Availability hasReport() {
        return reportEvent != null ? Availability.available() : Availability.unavailable("no report ready");
    }

    @Bean
    public AvailabilityProvider reportReady() {
        return this::hasReport;
    }

    @Command(name = "print-report",
            alias = {"pr"},
            description = "Print report",
            availabilityProvider = "reportReady")
    public void printReport() {
        Assert.notNull(reportEvent, "reportEvent is null");

        Metrics metrics = reportEvent.getMetrics();
        AnomalyWorkload anomalyWorkload = reportEvent.getWorkload();
        Settings settings = reportEvent.getSettings();

        Assert.notNull(metrics, "metrics is null");
        Assert.notNull(anomalyWorkload, "workload is null");

        console.yellow("Workload Settings:");
        console.green("Account Total: %d".formatted(settings.getNumAccounts()));
        console.green("Account Selection: %d (%.1f%%)".formatted(settings.getSelection(),
                (double) settings.getSelection() / (double) settings.getNumAccounts() * 100.0));
        console.green("Workers: %d".formatted(settings.getWorkers()));
        console.green("Iterations: %d".formatted(settings.getIterations()));
        console.green("Isolation Level: %s".formatted(settings.getIsolationLevel()));
        console.green("Lock Type: %s".formatted(settings.getLockType()));

        final DoubleSummaryStatistics summaryStatistics = metrics.getDurations()
                .stream()
                .mapToDouble(Duration::toMillis)
                .sorted()
                .summaryStatistics();

        console.yellow("Metrics:");
        console.green("Execution Time: %s".formatted(metrics.getTotalDuration()));
        console.green("Total Commits: %,d".formatted(metrics.getCommits()));
        console.green("Total Fails: %,d".formatted(metrics.getErrors()));
        console.green("Total Retries: %,d".formatted(metrics.getRetries()));
        console.green("Avg time in txn: %.1f ms".formatted(summaryStatistics.getAverage()));
        console.green("Cumulative time in txn: %.0f ms".formatted(summaryStatistics.getSum()));
        console.green("Min time in txn: %.1f ms".formatted(summaryStatistics.getMin()));
        console.green("Max time in txn: %.1f ms".formatted(summaryStatistics.getMax()));
        console.green("Total samples: %d".formatted(summaryStatistics.getCount()));

        final List<Double> allDurationMillis = metrics.getDurations().stream()
                .mapToDouble(Duration::toMillis)
                .sorted()
                .boxed()
                .toList();
        console.yellow("Latencies:");
        console.green("P50 latency: %.1f ms".formatted(Percentiles.calculate(allDurationMillis, .50)));
        console.green("P95 latency: %.1f ms".formatted(Percentiles.calculate(allDurationMillis, .95)));
        console.green("P99 latency: %.1f ms".formatted(Percentiles.calculate(allDurationMillis, .99)));
        console.green("P999 latency: %.1f ms".formatted(Percentiles.calculate(allDurationMillis, .999)));

        console.yellow("Consistency");

        Verification verification = anomalyWorkload.verify();
        if (verification.anomalyObserved()) {
            console.red("FAIL: %s".formatted(AsciiArt.flipTableRoughly()));
            anomalyWorkload.verify().details().forEach(s -> console.red(s));
        } else {
            console.green("SUCCESS: %s".formatted(AsciiArt.happy()));
            anomalyWorkload.verify().details().forEach(s -> console.green(s));
        }

        if (metrics.getErrors() > 0) {
            console.red("There are %d non-transient errors that may invalidate the consistency report!"
                    .formatted(metrics.getErrors()));
        }
    }

    @Command(name = "print-db",
            alias = {"pd"},
            description = "Print database info")
    public void printDatabase() {
        console.yellow("Database Metadata");

        DatabaseInfo.inspectDatabaseMetadata(dataSource,
                (k, v) -> console.green(k + ": %s".formatted(v)));

        console.green("Default Isolation: %s".formatted(schemaRepository.isolationLevel()));
        console.green("Database Version: %s".formatted(schemaRepository.databaseVersion()));
        console.green("Driver Version: %s".formatted(DatabaseInfo.driverVersion(dataSource)));
    }
}
