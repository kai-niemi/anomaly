package se.cloudneutral.anomaly.transaction;

import java.sql.SQLException;
import java.util.Set;

import org.springframework.dao.TransientDataAccessException;

/**
 * Decides whether a failed transaction can be retried from the start.
 */
public final class TransientErrors {
    /**
     * Vendor errors that don't use a 40xxx SQL state, as SQL state and vendor code pairs.
     */
    private static final Set<String> VENDOR_TRANSIENT = Set.of(
            "HY000:1205",  // MySQL ER_LOCK_WAIT_TIMEOUT (the whole transaction is rolled back before retrying)
            "72000:8177",  // Oracle ORA-08177 can't serialize access for this transaction
            "61000:60"     // Oracle ORA-00060 deadlock detected
    );

    private TransientErrors() {
    }

    public static boolean isTransient(Throwable ex) {
        // Includes the optimistic locking failures thrown by the CAS workloads
        if (ex instanceof TransientDataAccessException) {
            return true;
        }
        // Check every SQL exception in the cause chain: errors raised on commit arrive
        // wrapped in a TransactionSystemException, so the wrapper type says nothing
        for (Throwable t = ex; t != null; t = t.getCause()) {
            if (t instanceof SQLException sqlException && isTransient(sqlException)) {
                return true;
            }
            if (t.getCause() == t) {
                break;
            }
        }
        return false;
    }

    private static boolean isTransient(SQLException ex) {
        String state = ex.getSQLState();
        if (state == null) {
            return false;
        }
        // Class 40 (transaction rollback): serialization failure 40001 (PostgreSQL, CockroachDB,
        // MySQL 1213 deadlock), deadlock 40P01 (PostgreSQL)
        if (state.startsWith("40")) {
            return true;
        }
        return VENDOR_TRANSIENT.contains(state + ":" + ex.getErrorCode());
    }
}
