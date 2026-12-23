package se.cloudneutral.anomaly.repository;

import javax.sql.DataSource;

public class OracleSchemaRepository extends MySQLSchemaRepository {
    public OracleSchemaRepository(DataSource dataSource) {
        super(dataSource);
    }

    @Override
    public String databaseVersion() {
        return jdbcTemplate
                .queryForObject("SELECT banner FROM v$version", String.class);
    }

    @Override
    public String isolationLevel() {
        return jdbcTemplate
                .queryForObject("select distinct value from V$SES_OPTIMIZER_ENV where lower(name) like '%isolation%'",
                        String.class);
    }
}
