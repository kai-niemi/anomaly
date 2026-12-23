package se.cloudneutral.anomaly.repository;

import java.math.BigDecimal;
import java.util.function.Consumer;

public interface SchemaRepository {
    String databaseVersion();

    String isolationLevel();

    void createSchema();

    void createAccounts(BigDecimal initialBalance,
                        int count,
                        Consumer<Integer> progress);
}
