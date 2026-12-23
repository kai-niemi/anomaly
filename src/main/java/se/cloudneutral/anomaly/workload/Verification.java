package se.cloudneutral.anomaly.workload;

/**
 * Outcome of {@link AnomalyWorkload#verify}.
 *
 * @param anomalies number of anomalies observed (accounts, tuples or reads, depending on the workload)
 * @param summary   one line describing what was observed
 */
public record Verification(int anomalies, String summary) {
    public static Verification consistent(String summary) {
        return new Verification(0, summary);
    }

    public boolean anomalyObserved() {
        return anomalies > 0;
    }
}
