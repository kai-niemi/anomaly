package se.cloudneutral.anomaly.shell;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.annotation.Bean;
import org.springframework.core.NestedExceptionUtils;
import org.springframework.shell.core.command.annotation.Command;
import org.springframework.shell.core.command.annotation.CommandGroup;
import org.springframework.shell.core.command.annotation.Option;
import org.springframework.shell.core.command.availability.Availability;
import org.springframework.shell.core.command.availability.AvailabilityProvider;
import org.springframework.util.Assert;

import se.cloudneutral.anomaly.model.IsolationLevel;
import se.cloudneutral.anomaly.model.LockType;
import se.cloudneutral.anomaly.model.Settings;
import se.cloudneutral.anomaly.repository.AccountRepository;
import se.cloudneutral.anomaly.runner.ReportEvent;
import se.cloudneutral.anomaly.runner.WorkloadRunner;
import se.cloudneutral.anomaly.util.AnsiConsole;
import se.cloudneutral.anomaly.util.Multiplier;
import se.cloudneutral.anomaly.workload.AbstractAnomalyWorkload;
import se.cloudneutral.anomaly.workload.AnomalyWorkload;
import se.cloudneutral.anomaly.workload.LostUpdate;
import se.cloudneutral.anomaly.workload.NonRepeatableRead;
import se.cloudneutral.anomaly.workload.PhantomRead;
import se.cloudneutral.anomaly.workload.ReadSkew;
import se.cloudneutral.anomaly.workload.WorkloadBuilder;
import se.cloudneutral.anomaly.workload.WriteSkew;

@CommandGroup(name = Constants.WORKLOAD_COMMANDS)
public class WorkloadCommands {
    private static final Logger logger = LoggerFactory.getLogger(WorkloadCommands.class);

    @Autowired
    private ApplicationEventPublisher applicationEventPublisher;

    @Autowired
    private AnsiConsole console;

    @Autowired
    private WorkloadRunner workloadRunner;

    @Autowired
    private AccountRepository accountRepository;

    public Availability isIdle() {
        return workloadRunner.activeThreads() == 0
                ? Availability.available() : Availability.unavailable("workload is running");
    }

    public Availability isActive() {
        return workloadRunner.activeThreads() > 0
                ? Availability.available() : Availability.unavailable("no active workload");
    }

    @Bean
    public AvailabilityProvider workloadIdle() {
        return this::isIdle;
    }

    @Bean
    public AvailabilityProvider workloadActive() {
        return this::isActive;
    }

    @Command(name = "non-repeatable-read",
            alias = {"p2"},
            description = "Start non-repeatable/fuzzy read (P2) workload",
            availabilityProvider = "workloadIdle")
    public void nonRepeatableRead(
            @Option(description = "database isolation level", defaultValue = "read_committed")
            IsolationLevel isolationLevel,
            @Option(description = "application locking strategy", defaultValue = "none") LockType lockType,
            @Option(description = "read/write ratio", defaultValue = ".9") double readWriteRatio,
            @Option(description = "retry jitter", defaultValue = "false") boolean retryJitter,
            @Option(description = "random selection", defaultValue = "true") boolean randomSelection,
            @Option(description = "skip schema create (DML)", defaultValue = "false") boolean skipCreate,
            @Option(description = "skip init (DDL)", defaultValue = "false") boolean skipInit,
            @Option(description = "skip retry", defaultValue = "false") boolean skipRetry,
            @Option(description = "num accounts to load", defaultValue = "500") String numAccounts,
            @Option(description = "account selection", defaultValue = "50") int selection,
            @Option(description = "number of iterations", defaultValue = "100") String iterations,
            @Option(description = "number of worker threads (-1 denotes vCPU #)", defaultValue = "-1") int workers
    ) {
        execute(NonRepeatableRead.class, new Settings()
                .setIsolationLevel(isolationLevel)
                .setLockType(lockType)
                .setRetryJitter(retryJitter)
                .setRandomSelection(randomSelection)
                .setSkipCreate(skipCreate)
                .setSkipInit(skipInit)
                .setSkipRetry(skipRetry)
                .setNumAccounts(Multiplier.parseInt(numAccounts))
                .setSelection(selection)
                .setIterations(Multiplier.parseInt(iterations))
                .setReadWriteRatio(readWriteRatio)
                .setWorkers(workers));
    }

    @Command(name = "phantom-read",
            alias = {"p3"},
            description = "Start phantom read (P3) workload",
            availabilityProvider = "workloadIdle")
    public void phantomRead(
            @Option(description = "database isolation level", defaultValue = "read_committed")
            IsolationLevel isolationLevel,
            @Option(description = "application locking strategy", defaultValue = "none") LockType lockType,
            @Option(description = "read/write ratio", defaultValue = ".9") double readWriteRatio,
            @Option(description = "retry jitter", defaultValue = "false") boolean retryJitter,
            @Option(description = "random selection", defaultValue = "true") boolean randomSelection,
            @Option(description = "skip schema create (DML)", defaultValue = "false") boolean skipCreate,
            @Option(description = "skip init (DDL)", defaultValue = "false") boolean skipInit,
            @Option(description = "skip retry", defaultValue = "false") boolean skipRetry,
            @Option(description = "num accounts to load", defaultValue = "50k") String numAccounts,
            @Option(description = "account selection", defaultValue = "50") int selection,
            @Option(description = "number of iterations", defaultValue = "100") String iterations,
            @Option(description = "number of worker threads (-1 denotes vCPU #)", defaultValue = "-1") int workers
    ) {
        execute(PhantomRead.class, new Settings()
                .setIsolationLevel(isolationLevel)
                .setLockType(lockType)
                .setRetryJitter(retryJitter)
                .setRandomSelection(randomSelection)
                .setSkipCreate(skipCreate)
                .setSkipInit(skipInit)
                .setSkipRetry(skipRetry)
                .setNumAccounts(Multiplier.parseInt(numAccounts))
                .setSelection(selection)
                .setIterations(Multiplier.parseInt(iterations))
                .setReadWriteRatio(readWriteRatio)
                .setWorkers(workers));
    }

    @Command(name = "lost-update",
            alias = {"p4"},
            description = "Start lost update (P4) workload",
            availabilityProvider = "workloadIdle")
    public void lostUpdate(
            @Option(description = "database isolation level", defaultValue = "read_committed")
            IsolationLevel isolationLevel,
            @Option(description = "application locking strategy", defaultValue = "none") LockType lockType,
            @Option(description = "contention level", defaultValue = "2") int contentionLevel,
            @Option(description = "retry jitter", defaultValue = "false") boolean retryJitter,
            @Option(description = "random selection", defaultValue = "true") boolean randomSelection,
            @Option(description = "skip schema create (DML)", defaultValue = "false") boolean skipCreate,
            @Option(description = "skip init (DDL)", defaultValue = "false") boolean skipInit,
            @Option(description = "skip retry", defaultValue = "false") boolean skipRetry,
            @Option(description = "num accounts to load", defaultValue = "50k") String numAccounts,
            @Option(description = "account selection", defaultValue = "500") int selection,
            @Option(description = "number of iterations", defaultValue = "1k") String iterations,
            @Option(description = "number of worker threads (-1 denotes vCPU #)", defaultValue = "-1") int workers
    ) {
        execute(LostUpdate.class, new Settings()
                .setIsolationLevel(isolationLevel)
                .setLockType(lockType)
                .setContentionLevel(contentionLevel)
                .setRetryJitter(retryJitter)
                .setRandomSelection(randomSelection)
                .setSkipCreate(skipCreate)
                .setSkipInit(skipInit)
                .setSkipRetry(skipRetry)
                .setNumAccounts(Multiplier.parseInt(numAccounts))
                .setSelection(selection)
                .setIterations(Multiplier.parseInt(iterations))
                .setWorkers(workers));
    }

    @Command(name = "read-skew",
            alias = {"a5a"},
            description = "Start read skew (A5A) workload",
            availabilityProvider = "workloadIdle")
    public void readSkew(
            @Option(description = "database isolation level", defaultValue = "read_committed")
            IsolationLevel isolationLevel,
            @Option(description = "application locking strategy", defaultValue = "none") LockType lockType,
            @Option(description = "retry jitter", defaultValue = "false") boolean retryJitter,
            @Option(description = "random selection", defaultValue = "true") boolean randomSelection,
            @Option(description = "skip schema create (DML)", defaultValue = "false") boolean skipCreate,
            @Option(description = "skip init (DDL)", defaultValue = "false") boolean skipInit,
            @Option(description = "skip retry", defaultValue = "false") boolean skipRetry,
            @Option(description = "num accounts to load", defaultValue = "50k") String numAccounts,
            @Option(description = "account selection", defaultValue = "500") int selection,
            @Option(description = "number of iterations", defaultValue = "1k") String iterations,
            @Option(description = "number of worker threads (-1 denotes vCPU #)", defaultValue = "-1") int workers
    ) {
        execute(ReadSkew.class, new Settings()
                .setIsolationLevel(isolationLevel)
                .setLockType(lockType)
                .setRetryJitter(retryJitter)
                .setRandomSelection(randomSelection)
                .setSkipCreate(skipCreate)
                .setSkipInit(skipInit)
                .setSkipRetry(skipRetry)
                .setNumAccounts(Multiplier.parseInt(numAccounts))
                .setSelection(selection)
                .setIterations(Multiplier.parseInt(iterations))
                .setWorkers(workers));
    }

    @Command(name = "write-skew",
            alias = {"a5b"},
            description = "Start write skew (A5B) workload",
            availabilityProvider = "workloadIdle")
    public void writeSkew(
            @Option(description = "database isolation level", defaultValue = "read_committed")
            IsolationLevel isolationLevel,
            @Option(description = "application locking strategy", defaultValue = "none") LockType lockType,
            @Option(description = "retry jitter", defaultValue = "false") boolean retryJitter,
            @Option(description = "random selection", defaultValue = "true") boolean randomSelection,
            @Option(description = "skip schema create (DML)", defaultValue = "false") boolean skipCreate,
            @Option(description = "skip init (DDL)", defaultValue = "false") boolean skipInit,
            @Option(description = "skip retry", defaultValue = "false") boolean skipRetry,
            @Option(description = "num accounts to load", defaultValue = "50k") String numAccounts,
            @Option(description = "account selection", defaultValue = "20") int selection,
            @Option(description = "number of iterations", defaultValue = "1k") String iterations,
            @Option(description = "number of worker threads (-1 denotes vCPU #)", defaultValue = "-1") int workers
    ) {
        execute(WriteSkew.class, new Settings()
                .setIsolationLevel(isolationLevel)
                .setLockType(lockType)
                .setRetryJitter(retryJitter)
                .setRandomSelection(randomSelection)
                .setSkipCreate(skipCreate)
                .setSkipInit(skipInit)
                .setSkipRetry(skipRetry)
                .setNumAccounts(Multiplier.parseInt(numAccounts))
                .setSelection(selection)
                .setIterations(Multiplier.parseInt(iterations))
                .setWorkers(workers));
    }

    @Command(name = "cancel",
            alias = {"x"},
            description = "Cancel workload",
            availabilityProvider = "workloadActive")
    public void cancel() {
        Assert.isTrue(isActive().isAvailable(), "not active");
        workloadRunner.cancelAndWait();
    }

    private void execute(Class<? extends AbstractAnomalyWorkload> workloadType, Settings settings) {
        Assert.isTrue(isIdle().isAvailable(), "not idle");

        // One settings instance for the workload, the runner and the report
        final AnomalyWorkload anomalyWorkload = WorkloadBuilder.builder(workloadType)
                .withSettings(settings)
                .withAccountRepository(accountRepository)
                .build();

        workloadRunner.prepareWorkload(anomalyWorkload, settings);

        // Nothing reads the returned future, so every failure must be reported here:
        // an exception thrown from this callback would be dropped silently
        CompletableFuture.supplyAsync(() -> workloadRunner.executeAndWait(anomalyWorkload, settings))
                .whenComplete((metrics, throwable) -> {
                    if (throwable != null) {
                        reportFailure("Workload failed", throwable);
                        return;
                    }
                    try {
                        applicationEventPublisher.publishEvent(
                                new ReportEvent(WorkloadCommands.this, metrics, anomalyWorkload, settings));
                    } catch (RuntimeException e) {
                        reportFailure("Report failed (use 'pr' to print it again)", e);
                    }
                });
    }

    private void reportFailure(String message, Throwable throwable) {
        Throwable ex = throwable instanceof CompletionException && throwable.getCause() != null
                ? throwable.getCause() : throwable;
        logger.error(message, ex);
        try {
            console.red("%s: %s".formatted(message, NestedExceptionUtils.getMostSpecificCause(ex)));
        } catch (RuntimeException e) {
            logger.error("Unable to print failure to console", e);
        }
    }
}
