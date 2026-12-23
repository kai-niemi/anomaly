package se.cloudneutral.anomaly.workload;

import java.util.List;

/**
 * Outcome of {@link AnomalyWorkload#verify}.
 *
 * @param anomalies number of anomalies observed (accounts, tuples or reads, depending on the workload)
 * @param summary   one line describing what was observed
 */
public record Verification(int anomalies, String summary, List<String> details) {
    public static Verification withDetails(int anomalies, String summary, List<String> details) {
        return new Verification(anomalies, summary, details);
    }

    public boolean anomalyObserved() {
        return anomalies > 0;
    }
}
