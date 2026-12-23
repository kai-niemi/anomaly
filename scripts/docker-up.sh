#!/usr/bin/env bash
#
# Starts CockroachDB (localhost:26257) and creates the anomaly and anomaly_it databases.
# betting-system publishes the same port: stop its stack first.

set -euo pipefail

cd "$(dirname "$0")/.."

case "$(uname -s)" in
    MINGW*|MSYS*)
        export MSYS_NO_PATHCONV=1
        ;;
esac

if ! command -v docker >/dev/null 2>&1; then
    echo "Docker CLI not found." >&2
    exit 1
fi

if ! docker info >/dev/null; then
    echo "Docker engine is not running or is inaccessible." >&2
    exit 1
fi

#
# Commands below
#

echo "Starting CockroachDB..."
docker compose up -d --wait cockroachdb

echo "Initializing databases and cluster settings..."
docker compose run --rm --no-deps cockroach-init

echo "CockroachDB ready on localhost:26257 (DB console: http://localhost:8080)."
