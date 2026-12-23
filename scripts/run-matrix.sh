#!/usr/bin/env bash
#
# Runs the anomaly matrix (AnomalyMatrixTest, plus the isolation level and loader tests) against the
# anomaly_it database and prints the results table (target/anomaly-matrix-<profile>.md).
#
#   scripts/run-matrix.sh          # CockroachDB from compose.yaml (scripts/docker-up.sh first)
#   scripts/run-matrix.sh psql     # local PostgreSQL on localhost:5432, user root/root
#
# Exits non-zero if any cell differs from what the README claims.

set -euo pipefail

cd "$(dirname "$0")/.."

profile=${1:-crdb}

case "$profile" in
    crdb)
        # Workloads truncate the account table: only run against this project's cluster
        if ! docker compose ps --status running --services 2>/dev/null | grep -qx cockroachdb; then
            echo "The anomaly CockroachDB is not running (docker compose ps). Run scripts/docker-up.sh first." >&2
            echo "betting-system uses the same port: stop its stack before starting this one." >&2
            exit 1
        fi
        props=()
        ;;
    psql)
        export PGPASSWORD=${PGPASSWORD:-root}
        psql -X -q -h localhost -U root -d postgres -tAc "select 1 from pg_database where datname = 'anomaly_it'" \
            | grep -q 1 || psql -X -q -h localhost -U root -d postgres -c "create database anomaly_it"
        props=(-Danomaly.it.profile=psql
               "-Danomaly.it.url=jdbc:postgresql://localhost:5432/anomaly_it?sslmode=disable"
               -Danomaly.it.password="$PGPASSWORD")
        ;;
    *)
        echo "Unknown profile: $profile (crdb or psql)" >&2
        exit 1
        ;;
esac

status=0
./mvnw -B -Pit verify -Dsurefire.skip=true ${props[@]+"${props[@]}"} || status=$?

results="target/anomaly-matrix-${profile}.md"
if [[ -f "$results" ]]; then
    echo
    cat "$results"
fi
exit $status
