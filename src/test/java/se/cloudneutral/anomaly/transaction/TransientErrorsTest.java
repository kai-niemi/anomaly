package se.cloudneutral.anomaly.transaction;

import java.sql.SQLException;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.jdbc.UncategorizedSQLException;
import org.springframework.jdbc.support.SQLExceptionSubclassTranslator;
import org.springframework.transaction.TransactionSystemException;

import com.mysql.cj.jdbc.exceptions.SQLError;

import oracle.jdbc.driver.SQLStateMapping;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Exceptions are built the way the app receives them: by the vendor driver, then translated by the
 * translator JdbcTemplate and JdbcTransactionManager use by default (no sql-error-codes.xml).
 */
@Tag("unit")
class TransientErrorsTest {
    private static final SQLExceptionSubclassTranslator TRANSLATOR = new SQLExceptionSubclassTranslator();

    private static Exception translated(SQLException ex) {
        DataAccessException dae = TRANSLATOR.translate("test", "sql", ex);
        return dae != null ? dae : new UncategorizedSQLException("test", "sql", ex);
    }

    private static SQLException oracle(int errorCode) {
        for (SQLStateMapping m : SQLStateMapping.getMappings()) {
            if (m.isIncluded(errorCode)) {
                return m.newSQLException("ORA-" + errorCode, errorCode);
            }
        }
        throw new IllegalArgumentException("No mapping for " + errorCode);
    }

    private static SQLException mysql(String sqlState, int errorCode) {
        // The server sends the SQL state with the error, the driver picks the exception class
        return SQLError.createSQLException("MySQL " + errorCode, sqlState, errorCode, null);
    }

    @Test
    void postgresAndCockroachTransactionRollback() {
        assertThat(TransientErrors.isTransient(translated(new SQLException("serialization", "40001")))).isTrue();
        assertThat(TransientErrors.isTransient(translated(new SQLException("deadlock", "40P01")))).isTrue();
    }

    @Test
    void mysqlDeadlockAndLockWaitTimeout() {
        assertThat(TransientErrors.isTransient(translated(mysql("40001", 1213)))).isTrue();
        assertThat(TransientErrors.isTransient(translated(mysql("HY000", 1205)))).isTrue();
    }

    @Test
    void oracleCantSerializeAndDeadlock() {
        assertThat(TransientErrors.isTransient(translated(oracle(8177)))).isTrue();
        assertThat(TransientErrors.isTransient(translated(oracle(60)))).isTrue();
    }

    @Test
    void optimisticLockingFailure() {
        assertThat(TransientErrors.isTransient(new OptimisticLockingFailureException("version changed"))).isTrue();
    }

    @Test
    void commitErrorWrappedInTransactionSystemException() {
        TransactionSystemException transientCommit = new TransactionSystemException("commit failed", oracle(8177));
        assertThat(TransientErrors.isTransient(transientCommit)).isTrue();

        TransactionSystemException fatalCommit = new TransactionSystemException("commit failed",
                new SQLException("connection lost", "08006"));
        assertThat(TransientErrors.isTransient(fatalCommit)).isFalse();

        assertThat(TransientErrors.isTransient(new TransactionSystemException("no SQL cause"))).isFalse();
    }

    @Test
    void nonTransientErrors() {
        assertThat(TransientErrors.isTransient(translated(new SQLException("duplicate key", "23505")))).isFalse();
        assertThat(TransientErrors.isTransient(translated(new SQLException("connection lost", "08006")))).isFalse();
        assertThat(TransientErrors.isTransient(translated(mysql("HY000", 1062)))).isFalse();
        // Same vendor code as MySQL's lock wait timeout, but a different SQL state
        assertThat(TransientErrors.isTransient(translated(new SQLException("other", "42000", 1205)))).isFalse();
        assertThat(TransientErrors.isTransient(new IllegalStateException("Rows affected != 1"))).isFalse();
    }
}
