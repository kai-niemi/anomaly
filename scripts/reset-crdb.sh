#!/usr/bin/env bash
#
# Deletes the CockroachDB data volume and starts again from an empty cluster.

set -euo pipefail

cd "$(dirname "$0")/.."

case "$(uname -s)" in
    MINGW*|MSYS*)
        export MSYS_NO_PATHCONV=1
        ;;
esac

echo "WARNING: This will destroy all data in the anomaly CockroachDB cluster."
echo "Stop any running anomaly shell first."

read -r -p "Continue? [y/N] " confirm
[[ "$confirm" == [yY] ]] || exit 0

#
# Destructive commands below
#

docker compose down -v --remove-orphans

docker compose up -d --wait cockroachdb
docker compose run --rm --no-deps cockroach-init

docker compose ps

echo "CockroachDB reset complete."
