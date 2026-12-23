package se.cloudneutral.anomaly.workload;

import java.util.List;

/**
 * Outcome of {@link AnomalyWorkload#prepare()}.
 *
 * @param details additional workload specific details
 */
public record Preparation(List<String> details) {
    public static Preparation withDetails(List<String> details) {
        return new Preparation(details);
    }
}
