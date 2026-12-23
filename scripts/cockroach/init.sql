-- Run by scripts/docker-up.sh (cockroach-init service). Safe to run again.

CREATE DATABASE IF NOT EXISTS anomaly;

-- Integration-test database (it profile, ./mvnw -Pit verify). Never used by the shell.
CREATE DATABASE IF NOT EXISTS anomaly_it;

-- Without these, CockroachDB silently runs READ COMMITTED and REPEATABLE READ transactions as
-- SERIALIZABLE: no error, and no anomaly to observe.
SET CLUSTER SETTING sql.txn.read_committed_isolation.enabled = true;
-- CockroachDB 24.3 or later: on 24.1 and 24.2 this setting doesn't exist and the statement fails
SET CLUSTER SETTING sql.txn.repeatable_read_isolation.enabled = true;
