package se.cloudneutral.anomaly.repository;

import javax.sql.DataSource;

public class PostgresAccountRepository extends AbstractAccountRepository {
    public PostgresAccountRepository(DataSource dataSource) {
        super(dataSource);
    }
}
