package se.cloudneutral.anomaly.transaction;

import java.lang.reflect.UndeclaredThrowableException;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.DoubleSummaryStatistics;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

import org.springframework.dao.ConcurrencyFailureException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.DefaultTransactionDefinition;
import org.springframework.transaction.support.TransactionCallback;

public class RetryableTransactionWrapper extends NonRetryableTransactionWrapper {
    private static final Duration MAX_BACKOFF = Duration.ofSeconds(30);

    private static final int MAX_RETRIES = 30;

    private boolean retryJitter;

    private int maxRetries = MAX_RETRIES;

    public RetryableTransactionWrapper(PlatformTransactionManager transactionManager) {
        super(transactionManager);
    }

    public RetryableTransactionWrapper setMaxRetries(int maxRetries) {
        this.maxRetries = maxRetries;
        return this;
    }

    public RetryableTransactionWrapper setRetryJitter(boolean retryJitter) {
        this.retryJitter = retryJitter;
        return this;
    }

    @Override
    public <T> T execute(TransactionCallback<T> action,
                         Consumer<List<Duration>> durations) {
        final DefaultTransactionDefinition transactionDefinition = new DefaultTransactionDefinition();
        transactionDefinition.setName(Thread.currentThread().getName());
        transactionDefinition.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        transactionDefinition.setIsolationLevelName("ISOLATION_" + isolationLevel.name().toUpperCase());

        final List<Duration> times = new ArrayList<>(maxRetries);

        for (int iteration = 1; iteration <= maxRetries; iteration++) {
            final Instant startTime = Instant.now();

            final TransactionStatus status = transactionManager.getTransaction(transactionDefinition);

            try {
                T result = action.doInTransaction(status);

                transactionManager.commit(status);

                times.add(Duration.between(startTime, Instant.now()));
                durations.accept(times);

                if (iteration > 1) {
                    final DoubleSummaryStatistics summary = times
                            .stream()
                            .mapToDouble(Duration::toMillis)
                            .sorted()
                            .summaryStatistics();
                    logger.debug("Recovered from transient error in call %d/%d (total: %.0f ms, avg: %.0f ms)"
                            .formatted(
                                    iteration,
                                    maxRetries,
                                    summary.getSum(),
                                    summary.getAverage()
                            ));
                }

                return result;
            } catch (Exception ex) {
                // No-op if the transaction already completed (failed commit)
                rollbackOnException(status, ex);

                // Retry only transient errors, including those raised on commit. Anything else
                // (such as a lost connection) fails the transaction right away.
                if (!TransientErrors.isTransient(ex)) {
                    throw ex;
                }
                if (iteration < maxRetries) {
                    handleTransientException(ex, iteration);
                }
            } catch (Throwable ex) {
                // Fatal error
                rollbackOnException(status, ex);
                throw new UndeclaredThrowableException(ex,
                        "TransactionCallback threw undeclared checked exception");
            }

            times.add(Duration.between(startTime, Instant.now()));
        }

        throw new ConcurrencyFailureException("Too many transient errors %d - giving up".formatted(maxRetries));
    }

    private void handleTransientException(Exception exception,
                                          int numCalls) {
        try {
            long backoffMillis = backoffMillis(numCalls);
            if (logger.isWarnEnabled()) {
                logger.warn("Transient error in call %d/%d (backoff for %d ms): %s"
                        .formatted(
                                numCalls,
                                maxRetries,
                                backoffMillis,
                                exception.toString()));
            }
            TimeUnit.MILLISECONDS.sleep(backoffMillis);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private long backoffMillis(int numCalls) {
        long jitter = retryJitter ? ThreadLocalRandom.current().nextInt(1000) : 0;
        double expBackoff = Math.pow(2.0, numCalls) + 100;
        return Math.min((long) (expBackoff + jitter), MAX_BACKOFF.toMillis());
    }
}
