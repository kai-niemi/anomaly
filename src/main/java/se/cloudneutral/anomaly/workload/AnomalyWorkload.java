package se.cloudneutral.anomaly.workload;

import java.time.Duration;
import java.util.List;

import se.cloudneutral.anomaly.model.Settings;
import se.cloudneutral.anomaly.transaction.TransactionWrapper;

/**
 * A workload that reproduces one transaction anomaly. Its {@link Settings} are passed to the
 * constructor; the caller that created them also hands them to the runner and the report.
 */
public interface AnomalyWorkload {
    /**
     * Prepares the workload for execution.
     */
    Preparation prepare();

    List<Duration> execute(TransactionWrapper transactionWrapper);

    /**
     * Checks the invariant the workload protects and prints the outcome.
     */
    Verification verify();
}
