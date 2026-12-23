package se.cloudneutral.anomaly.util;

import java.util.List;

public abstract class Percentiles {
    private Percentiles() {
    }

    public static double calculate(List<Double> orderedList, double percentile) {
        if (percentile < 0 || percentile > 1) {
            throw new IllegalArgumentException(">=0 N <=1");
        }
        if (!orderedList.isEmpty()) {
            int index = (int) Math.ceil(percentile * orderedList.size());
            return orderedList.get(index - 1);
        }
        return 0f;
    }
}
