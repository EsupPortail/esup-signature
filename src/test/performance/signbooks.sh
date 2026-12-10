#!/usr/bin/env bash
# Disposable PostgreSQL, actual repository HQL, legacy/new results and timings.
# Usage: bash src/test/performance/signbooks.sh
set -euo pipefail
cd "$(dirname "$0")/../../.."
container="es-signbooks-perf-$$"
cleanup() {
    docker rm -fv "$container" >/dev/null 2>&1 || true
}
trap cleanup EXIT
trap 'exit 130' INT
trap 'exit 143' TERM
docker run --name "$container" --label esup.task=signbooks-perf \
    -e POSTGRES_HOST_AUTH_METHOD=trust -e POSTGRES_DB=signbooks_perf \
    -p 127.0.0.1::5432 -d postgres:17 >/dev/null
for attempt in {1..30}; do
    if docker exec "$container" pg_isready -h 127.0.0.1 -U postgres -d signbooks_perf >/dev/null 2>&1; then
        break
    fi
    sleep 1
done
docker exec "$container" pg_isready -h 127.0.0.1 -U postgres -d signbooks_perf >/dev/null
port="$(docker port "$container" 5432/tcp)"
port="${port##*:}"
mvn -q -Dtest=SignBookQueriesPerformanceTest,SignBookServiceTest \
    "-Dsignbooks.test.jdbc-url=jdbc:postgresql://127.0.0.1:${port}/signbooks_perf?user=postgres&prepareThreshold=1" \
    -DskipDockerCompose=true -Dskip.installnodenpm -Dskip.npm test "$@"
