package se.cloudneutral.anomaly.repository;

import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;
import java.util.function.Consumer;

import javax.sql.DataSource;

import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.data.util.Pair;
import org.springframework.jdbc.core.JdbcTemplate;

import se.cloudneutral.anomaly.model.Account;
import se.cloudneutral.anomaly.model.AccountType;
import se.cloudneutral.anomaly.model.LockType;

public abstract class AbstractAccountRepository implements AccountRepository {
    protected final JdbcTemplate jdbcTemplate;

    public AbstractAccountRepository(DataSource dataSource) {
        this.jdbcTemplate = new JdbcTemplate(dataSource);
    }

    @Override
    public void createAccount(Account account) {
        jdbcTemplate.update("INSERT INTO account(id,type,balance,name)"
                            + " values(?,?,?,?)", ps -> {
            ps.setLong(1, account.getId().getId());
            ps.setString(2, account.getId().getType());
            ps.setBigDecimal(3, account.getBalance());
            ps.setString(4, account.getName());
        });
    }

    @Override
    public int deleteAddedAccounts(Long id) {
        return jdbcTemplate.update("delete from account where id=? and type not in (?,?)", ps -> {
            ps.setLong(1, id);
            ps.setString(2, AccountType.checking.name());
            ps.setString(3, AccountType.credit.name());
        });
    }

    @Override
    public Account findAccountById(Account.Id id, LockType lock) {
        return jdbcTemplate.queryForObject(
                "SELECT * FROM account WHERE id = ? AND type = ?"
                + (lock == LockType.for_update ? " FOR UPDATE" :
                        lock == LockType.for_share ? " FOR SHARE" : ""),
                (rs, rowNum) -> toAccount(rs),
                id.getId(),
                id.getType());
    }

    @Override
    public List<Account> findAccountTuplesById(Long id, LockType lock) {
        return jdbcTemplate.query(
                "SELECT * FROM account WHERE id=?"
                + (lock == LockType.for_update ? " FOR UPDATE" :
                        lock == LockType.for_share ? " FOR SHARE" : ""),
                ps -> {
                    ps.setLong(1, id);
                }, (rs, rowNum) -> toAccount(rs));
    }

    @Override
    public List<Account> findAccounts(int limit, boolean random) {
        return jdbcTemplate.query(
                random ? "SELECT * FROM account ORDER BY random() LIMIT ?"
                        : "SELECT * FROM account ORDER BY id LIMIT ?",
                ps -> {
                    ps.setInt(1, limit);
                    ps.setFetchSize(limit);
                }, (rs, rowNum) -> toAccount(rs));
    }

    protected Account toAccount(ResultSet res) throws SQLException {
        return new Account()
                .setId(new Account.Id(
                        res.getLong("id"),
                        res.getString("type")))
                .setBalance(res.getBigDecimal("balance"))
                .setVersion(res.getInt("version"));
    }

    @Override
    public void updateBalance(Account account) {
        int rowsUpdated = jdbcTemplate.update(
                "UPDATE account SET balance = ? "
                + "WHERE id = ? and type=?", ps -> {
                    ps.setBigDecimal(1, account.getBalance());
                    ps.setLong(2, account.getId().getId());
                    ps.setString(3, account.getId().getType());
                });

        if (rowsUpdated != 1) {
            throw new IllegalStateException("Rows affected != 1");
        }
    }

    @Override
    public void updateBalanceCAS(Account account) {
        int rowsUpdated = jdbcTemplate.update(
                "UPDATE account SET balance = ?, version = version + 1 "
                + "WHERE id = ? AND type=? AND version=?", ps -> {
                    ps.setBigDecimal(1, account.getBalance());
                    ps.setLong(2, account.getId().getId());
                    ps.setString(3, account.getId().getType());
                    ps.setInt(4, account.getVersion());
                });

        if (rowsUpdated != 1) {
            throw new OptimisticLockingFailureException("Rows affected not 1 but " + rowsUpdated + " for " + account);
        }
    }

    @Override
    public void addBalance(Long id,
                           AccountType type,
                           BigDecimal amount) {
        addBalance(new Account.Id(id, type), amount);
    }

    @Override
    public void addBalance(Account.Id id,
                           BigDecimal amount) {
        int rowsUpdated = jdbcTemplate.update(
                "UPDATE account SET balance = balance + ?, version = version + 1 " +
                "WHERE id = ? AND type=?", ps -> {
                    ps.setBigDecimal(1, amount);
                    ps.setLong(2, id.getId());
                    ps.setString(3, id.getType());
                });

        if (rowsUpdated != 1) {
            throw new IllegalStateException("Rows affected not 1 but " + rowsUpdated + " for " + id);
        }
    }

    @Override
    public void addBalanceCAS(List<Account> tuple,
                              AccountType type,
                              BigDecimal amount) {
        if (tuple.isEmpty()) {
            throw new IllegalArgumentException("Empty account tuple");
        }

        // Adds the amount to one row but bumps the version of every row in the tuple, guarded by
        // the versions that were read. Checking only the written row is not enough to prevent
        // write skew: two transactions writing different rows would both pass their own check.
        String versionPredicate = String.join(" OR ",
                tuple.stream().map(a -> "(type = ? AND version = ?)").toList());

        Long id = tuple.getFirst().getId().getId();

        int rowsUpdated = jdbcTemplate.update(
                "UPDATE account SET balance = balance + CASE WHEN type = ? THEN ? ELSE 0 END, "
                + "version = version + 1 "
                + "WHERE id = ? AND (" + versionPredicate + ")", ps -> {
                    int i = 1;
                    ps.setString(i++, type.name());
                    ps.setBigDecimal(i++, amount);
                    ps.setLong(i++, id);
                    for (Account a : tuple) {
                        ps.setString(i++, a.getId().getType());
                        ps.setInt(i++, a.getVersion());
                    }
                });

        if (rowsUpdated != tuple.size()) {
            throw new OptimisticLockingFailureException("Rows affected %d, expected %d for id: %s type: %s amount: %s"
                    .formatted(rowsUpdated, tuple.size(), id, type, amount));
        }
    }

    @Override
    public BigDecimal totalAccountBalance(Long id) {
        return this.jdbcTemplate.queryForObject(
                "select sum(balance) from account where id=?",
                (rs, rowNum) -> rs.getBigDecimal(1),
                id
        );
    }

    @Override
    public void findNegativeBalances(Consumer<Pair<Long, BigDecimal>> consumer) {
        this.jdbcTemplate.query(
                "select id, sum(balance) total from account group by id",
                rs -> {
                    Long id = rs.getLong(1);
                    BigDecimal balance = rs.getBigDecimal(2);
                    if (balance.compareTo(BigDecimal.ZERO) < 0) {
                        consumer.accept(Pair.of(id, balance));
                    }
                }
        );
    }

    @Override
    public BigDecimal sumTotalBalance() {
        return jdbcTemplate.queryForObject("select sum(balance) from account WHERE 1=1",
                BigDecimal.class);
    }
}
