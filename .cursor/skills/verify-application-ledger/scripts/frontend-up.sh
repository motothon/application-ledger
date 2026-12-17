#!/usr/bin/env bash
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
# shellcheck source=lib/common.sh
source "${SCRIPT_DIR}/lib/common.sh"

init_state_file
port="${VERIFY_FRONTEND_PORT:?}"
if port_listening "$port"; then
  record "frontend port ${port} already in use before start"
  exit 1
fi
record "starting frontend on port ${port}"
export BACKEND_BASE_URL="http://127.0.0.1:${VERIFY_BACKEND_PORT:?}"
export APP_BASE_URL="http://localhost:${port}"
export AUTH_ISSUER="${AUTH_ISSUER:-http://localhost:5673/realms/application-ledger}"
export AUTH_CLIENT_ID="${AUTH_CLIENT_ID:-application-ledger-web}"
export AUTH_CLIENT_SECRET="${AUTH_CLIENT_SECRET:-dev-only-dummy-secret}"
export AUTH_SESSION_SECRET="${AUTH_SESSION_SECRET:-dev-only-dummy-session-secret-key}"
setsid bash -c "cd \"${VERIFY_ROOT}/frontend\" && exec npx next start -p \"${port}\"" \
  >>"${VERIFY_OUT}/frontend.log" 2>&1 &
pid=$!
state_write frontendPid "$pid"
state_write frontendPort "$port"

for _ in $(seq 1 60); do
  if ! kill -0 "$pid" 2>/dev/null; then
    record "frontend process exited"
    exit 1
  fi
  if port_listening "$port"; then
    code="$(curl -sS -o /dev/null -w '%{http_code}' "http://127.0.0.1:${port}/" 2>/dev/null || echo 000)"
    if [[ "$code" =~ ^[0-9]+$ ]] && [[ "$code" != "000" ]]; then
      record "frontend responding on ${port} pid ${pid}"
      exit 0
    fi
  fi
  sleep 1
done
record "frontend did not respond within 60s"
exit 1
