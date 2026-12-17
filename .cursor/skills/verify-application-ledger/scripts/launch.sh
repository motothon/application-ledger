#!/usr/bin/env bash
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
# shellcheck source=lib/common.sh
source "${SCRIPT_DIR}/lib/common.sh"

init_state_file
port="${VERIFY_BACKEND_PORT:?}"
jar="${VERIFY_ROOT}/backend/target/application-ledger-0.0.1-SNAPSHOT.jar"
if [[ ! -f "$jar" ]]; then
  record "building backend jar"
  (cd "${VERIFY_ROOT}/backend" && ./mvnw -B -DskipTests package >>"${VERIFY_OUT}/verify.log" 2>&1)
fi

if port_listening "$port"; then
  record "backend port ${port} already in use before start"
  exit 1
fi
record "starting backend on port ${port}"
setsid bash -c "export SPRING_DATASOURCE_URL=\"jdbc:postgresql://127.0.0.1:${VERIFY_DB_PORT}/${VERIFY_DB_NAME}\"; \
export SPRING_DATASOURCE_USERNAME=\"${VERIFY_DB_USER}\"; \
export SPRING_DATASOURCE_PASSWORD=\"${VERIFY_DB_PASSWORD}\"; \
exec java -jar \"${jar}\" --server.port=\"${port}\"" >>"${VERIFY_OUT}/app.log" 2>&1 &
pid=$!
state_write backendPid "$pid"
state_write backendPort "$port"

for _ in $(seq 1 60); do
  if ! kill -0 "$pid" 2>/dev/null; then
    record "backend process exited"
    exit 1
  fi
  if port_listening "$port" && curl -sS -o /dev/null -w '' "http://127.0.0.1:${port}/" 2>/dev/null; then
    record "backend responding on ${port} pid ${pid}"
    exit 0
  fi
  sleep 1
done
record "backend did not respond within 60s"
exit 1
