package se.cloudneutral.anomaly.repository;

import java.util.List;

import javax.sql.DataSource;

import se.cloudneutral.anomaly.model.Account;
import se.cloudneutral.anomaly.model.LockType;

public class OracleAccountRepository extends MySQLAccountRepository {
    public OracleAccountRepository(DataSource dataSource) {
        super(dataSource);
    }

    @Override
    public List<Account> findAccounts(int limit, boolean random) {
        return jdbcTemplate.query(random
                        ? "SELECT * FROM (select * from account ORDER BY DBMS_RANDOM.RANDOM) where rownum<?"
                        : "SELECT * FROM account order by id where rownum<?",
                ps -> {
                    ps.setInt(1, limit);
                    ps.setFetchSize(limit);
                }, (rs, rowNum) -> toAccount(rs));
    }

    @Override
    public Account findAccountById(Account.Id id, LockType lock) {
        if (lock == LockType.for_share) {
            jdbcTemplate.execute("LOCK TABLE account IN SHARE MODE");
        }
        return jdbcTemplate.queryForObject(
                "SELECT * FROM account WHERE id = ? AND type = ?"
                + (lock == LockType.for_update ? " FOR UPDATE" : ""),
                (rs, rowNum) -> toAccount(rs),
                id.getId(),
                id.getType());
    }

    @Override
    public List<Account> findAccountTuplesById(Long id, LockType lock) {
        if (lock == LockType.for_share) {
            jdbcTemplate.execute("LOCK TABLE account IN SHARE MODE");
        }
        return jdbcTemplate.query(
                "SELECT * FROM account WHERE id=?"
                + (lock == LockType.for_update ? " FOR UPDATE" : ""),
                ps -> {
                    ps.setLong(1, id);
                }, (rs, rowNum) -> toAccount(rs));
    }

}
