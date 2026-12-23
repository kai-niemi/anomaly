package se.cloudneutral.anomaly.runner;

import org.springframework.context.ApplicationEvent;

import se.cloudneutral.anomaly.model.Settings;
import se.cloudneutral.anomaly.workload.AnomalyWorkload;

public class ReportEvent extends ApplicationEvent {
    private final AnomalyWorkload anomalyWorkload;

    private final Settings settings;

    private final Metrics metrics;

    public ReportEvent(Object source, Metrics metrics, AnomalyWorkload anomalyWorkload, Settings settings) {
        super(source);
        this.metrics = metrics;
        this.anomalyWorkload = anomalyWorkload;
        this.settings = settings;
    }

    public Settings getSettings() {
        return settings;
    }

    public AnomalyWorkload getWorkload() {
        return anomalyWorkload;
    }

    public Metrics getMetrics() {
        return metrics;
    }
}
