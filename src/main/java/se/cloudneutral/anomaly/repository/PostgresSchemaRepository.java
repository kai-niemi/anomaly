package se.cloudneutral.anomaly.repository;

import javax.sql.DataSource;

public class PostgresSchemaRepository extends DefaultSchemaRepository {
    public PostgresSchemaRepository(DataSource dataSource) {
        super(dataSource);
    }

    @Override
    protected String generateSeriesSQL() {
        // Draw ids from the sequence: a plain series would repeat 1..n in every batch
        return "select nextval('account_seq') FROM generate_series(1, ?) AS i";
    }
}
