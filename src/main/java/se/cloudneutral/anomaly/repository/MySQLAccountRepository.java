package se.cloudneutral.anomaly.repository;

import java.util.List;

import javax.sql.DataSource;

import se.cloudneutral.anomaly.model.Account;

public class MySQLAccountRepository extends AbstractAccountRepository {
    public MySQLAccountRepository(DataSource dataSource) {
        super(dataSource);
    }

    @Override
    public List<Account> findAccounts(int limit, boolean random) {
        return jdbcTemplate.query(random ? "SELECT * FROM account ORDER BY rand() LIMIT ?"
                        : "SELECT * FROM account ORDER BY id LIMIT ?",
                ps -> {
                    ps.setInt(1, limit);
                    ps.setFetchSize(limit);
                }, (rs, rowNum) -> toAccount(rs));
    }
}
