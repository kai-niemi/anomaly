#!/usr/bin/env bash
#
# Starts the anomaly shell. The default profile is psql (from application.yml); pass another with
# --profiles, for example: ./run.sh --profiles crdb. All arguments go to the app (see --help).

set -euo pipefail

# The jar, mvnw and config/application.yml (profile settings) are found relative to the project folder
cd "$(dirname "$0")"

if [ "$(whoami)" == "root" ]; then
    echo "[ FAIL ] Do NOT run as root!" >&2
    exit 1
fi

jarfile=target/anomaly.jar

if [ ! -f "$jarfile" ]; then
    ./mvnw clean install
fi

exec java -jar "$jarfile" "$@"
