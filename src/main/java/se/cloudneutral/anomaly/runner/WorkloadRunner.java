package se.cloudneutral.anomaly.runner;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.IntStream;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.annotation.AnnotationUtils;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.util.Assert;

import se.cloudneutral.anomaly.model.Settings;
import se.cloudneutral.anomaly.repository.SchemaRepository;
import se.cloudneutral.anomaly.transaction.NonRetryableTransactionWrapper;
import se.cloudneutral.anomaly.transaction.RetryableTransactionWrapper;
import se.cloudneutral.anomaly.transaction.TransactionWrapper;
import se.cloudneutral.anomaly.util.AnsiConsole;
import se.cloudneutral.anomaly.util.AsciiArt;
import se.cloudneutral.anomaly.workload.AnomalyWorkload;
import se.cloudneutral.anomaly.workload.InitializationException;
import se.cloudneutral.anomaly.workload.WorkloadTitle;

@Component
public class WorkloadRunner {
    private final Logger logger = LoggerFactory.getLogger(getClass());

    @Autowired
    private PlatformTransactionManager platformTransactionManager;

    @Autowired
    private SchemaRepository schemaRepository;

    @Autowired
    private AnsiConsole console;

    private ExecutorService executorService
            = Executors.newFixedThreadPool(Runtime.getRuntime().availableProcessors());

    private final Deque<Future<List<Duration>>> futures = new ArrayDeque<>();

    public int activeThreads() {
        return futures.size();
    }

    public void cancelAndWait() {
        logger.info("Cancelling %d futures..".formatted(futures.size()));

        if (!executorService.isShutdown()) {
            executorService.shutdownNow();
        }

        while (!futures.isEmpty()) {
            futures.pop().cancel(true);
        }

        try {
            while (!executorService.awaitTermination(5, TimeUnit.SECONDS)) {
                logger.warn("Awaiting termination..");
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } finally {
            logger.info("Cancelled all futures");
        }
    }

    public void prepareWorkload(AnomalyWorkload anomalyWorkload, Settings settings) {
        WorkloadTitle workloadTitle = AnnotationUtils.findAnnotation(anomalyWorkload.getClass(), WorkloadTitle.class);
        Assert.notNull(workloadTitle, "workloadTitle is null");

        if (!futures.isEmpty()) {
            throw new IllegalStateException("Workers still running");
        }

        if (settings.getSelection() <= settings.getContentionLevel()) {
            throw new InitializationException("Account selection must be > than contention level");
        }

        if (settings.getSelection() > settings.getNumAccounts()) {
            throw new InitializationException("Selection (%d) larger than number of accounts (%d)!"
                    .formatted(settings.getSelection(), settings.getNumAccounts()));
        }

        console.green("Preparing '%s' workload..".formatted(workloadTitle.value()));

        if (!settings.isSkipCreate()) {
            schemaRepository.createSchema();
        } else {
            console.green("Skip schema creation");
        }

        if (!settings.isSkipInit()) {
            AtomicInteger c = new AtomicInteger();
            schemaRepository.createAccounts(
                    new BigDecimal("500.00"), settings.getNumAccounts(),
                    v -> AsciiArt.printProgressBar(
                            settings.getNumAccounts(),
                            c.addAndGet(v),
                            "Creating %,d accounts".formatted(settings.getNumAccounts())
                    ));
        } else {
            console.green("Skip data init");
        }

        anomalyWorkload.prepare().details().forEach(s -> console.yellow(s));
    }

    public Metrics executeAndWait(AnomalyWorkload anomalyWorkload, Settings settings) {
        final Instant startTime = Instant.now();
        final List<Duration> durations = new ArrayList<>();
        int retries = 0;
        int commits = 0;
        int errors = 0;

        try {
            this.executorService = Executors.newFixedThreadPool(settings.getWorkers());

            final TransactionWrapper transactionWrapper = transactionWrapper(settings);

            // Submit workers
            IntStream.rangeClosed(1, settings.getIterations())
                    .forEach(value -> futures.add(executorService.submit(() ->
                            anomalyWorkload.execute(transactionWrapper))));

            final ProgressMeter progressMeter = new ProgressMeter()
                    .setStartTime(startTime)
                    .setTotal(settings.getIterations());

            // Await completion
            while (!futures.isEmpty()) {
                progressMeter.setCurrent(settings.getIterations() - futures.size());
                progressMeter.setLabel("[%,d futures remain]".formatted(futures.size()));
                progressMeter.printProgressBar();

                try {
                    List<Duration> txnDurations = futures.pop().get();
                    durations.addAll(txnDurations);
                    retries += (txnDurations.size() - 1); // More than one duration means at least one retry
                    commits++;
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    logger.error("Interrupted", e);
                    errors++;
                    break;
                } catch (ExecutionException e) {
                    // Keep collecting: stopping here would report while workers are still
                    // running and leave the remaining futures queued (shell stuck as "running")
                    logger.warn("Transaction failed: {}", e.getCause().toString());
                    errors++;
                }
            }
        } finally {
            executorService.shutdown();
        }

        Metrics metrics = new Metrics();
        metrics.setDurations(durations);
        metrics.setTotalDuration(Duration.between(startTime, Instant.now()));
        metrics.setRetries(retries);
        metrics.setCommits(commits);
        metrics.setErrors(errors);

        return metrics;
    }

    private TransactionWrapper transactionWrapper(Settings settings) {
        return settings.isSkipRetry()
                ? new NonRetryableTransactionWrapper(platformTransactionManager)
                .setIsolationLevel(settings.getIsolationLevel())
                : new RetryableTransactionWrapper(platformTransactionManager)
                .setRetryJitter(settings.isRetryJitter())
                .setIsolationLevel(settings.getIsolationLevel());
    }
}
