#!/usr/bin/env bash
#
# Stops CockroachDB and keeps its data volume. Use scripts/reset-crdb.sh to delete the data.

set -euo pipefail

cd "$(dirname "$0")/.."

docker compose down --remove-orphans
