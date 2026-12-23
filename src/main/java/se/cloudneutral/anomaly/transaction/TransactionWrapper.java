package se.cloudneutral.anomaly.transaction;

import java.time.Duration;
import java.util.List;
import java.util.function.Consumer;

import org.springframework.transaction.support.TransactionCallback;

public interface TransactionWrapper {
    <T> T execute(TransactionCallback<T> action, Consumer<List<Duration>> durations);
}
