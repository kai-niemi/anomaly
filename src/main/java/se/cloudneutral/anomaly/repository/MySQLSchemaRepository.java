package se.cloudneutral.anomaly.repository;

import java.math.BigDecimal;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.util.List;
import java.util.function.Consumer;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import javax.sql.DataSource;

import org.springframework.jdbc.core.BatchPreparedStatementSetter;

import se.cloudneutral.anomaly.model.AccountType;
import se.cloudneutral.anomaly.util.RandomData;

public class MySQLSchemaRepository extends AbstractSchemaRepository {
    public MySQLSchemaRepository(DataSource dataSource) {
        super(dataSource);
    }

    @Override
    public String isolationLevel() {
        return jdbcTemplate
                .queryForObject("SELECT @@transaction_ISOLATION", String.class);
    }

    @Override
    public void createAccounts(BigDecimal initialBalance,
                               int count,
                               Consumer<Integer> progress) {
        jdbcTemplate.execute("TRUNCATE table account");

        for (List<Integer> batch : IntStream.rangeClosed(1, count / 2)
                .boxed()
                .collect(Collectors.groupingBy(it -> it / BATCH_SIZE))
                .values()) {
            jdbcTemplate.batchUpdate("INSERT INTO account(id,balance,name,type)"
                                     + " values(?,?,?,?)", new BatchPreparedStatementSetter() {
                @Override
                public void setValues(PreparedStatement ps, int i) throws SQLException {
                    ps.setLong(1, batch.get(i));
                    ps.setBigDecimal(2, initialBalance);
                    ps.setString(3, RandomData.randomString(32));
                    ps.setString(4, AccountType.checking.name());
                }

                @Override
                public int getBatchSize() {
                    return batch.size();
                }
            });

            progress.accept(batch.size());

            jdbcTemplate.batchUpdate("INSERT INTO account(id,balance,name,type)"
                                     + " values(?,?,?,?)", new BatchPreparedStatementSetter() {
                @Override
                public void setValues(PreparedStatement ps, int i) throws SQLException {
                    ps.setLong(1, batch.get(i));
                    ps.setBigDecimal(2, initialBalance);
                    ps.setString(3, RandomData.randomString(32));
                    ps.setString(4, AccountType.credit.name());
                }

                @Override
                public int getBatchSize() {
                    return batch.size();
                }
            });

            progress.accept(batch.size());
        }
    }
}
