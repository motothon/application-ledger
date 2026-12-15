#!/usr/bin/env bash
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
VERIFY_SKILL="${VERIFY_SKILL:-$(cd "${SCRIPT_DIR}/.." && pwd)}"
VERIFY_ROOT="${VERIFY_ROOT:-$(cd "${VERIFY_SKILL}/../../.." && pwd)}"
export VERIFY_SKILL VERIFY_ROOT
# shellcheck source=lib/common.sh
source "${SCRIPT_DIR}/lib/common.sh"

if [[ ! -f "${VERIFY_STATE_FILE:-}" ]]; then
  exit 0
fi

kill_pid() {
  local pid="$1" label="$2"
  if [[ -z "$pid" || "$pid" == "null" ]]; then
    return 0
  fi
  if kill -0 "$pid" 2>/dev/null; then
    record "stopping ${label} pid ${pid}"
    local child
    while IFS= read -r child; do
      [[ -z "$child" ]] && continue
      kill "$child" 2>/dev/null || true
    done < <(pgrep -P "$pid" 2>/dev/null || true)
    kill "$pid" 2>/dev/null || true
    for _ in $(seq 1 20); do
      kill -0 "$pid" 2>/dev/null || return 0
      sleep 1
    done
    kill -9 "$pid" 2>/dev/null || true
    while IFS= read -r child; do
      [[ -z "$child" ]] && continue
      kill -9 "$child" 2>/dev/null || true
    done < <(pgrep -P "$pid" 2>/dev/null || true)
  fi
}

bp="$(state_read backendPid 2>/dev/null || echo "")"
fp="$(state_read frontendPid 2>/dev/null || echo "")"
kill_pid "$bp" "backend"
kill_pid "$fp" "frontend"

cname="$(state_read dbContainer 2>/dev/null || echo "")"
if [[ -n "$cname" && "$cname" != "null" ]]; then
  if docker ps -a --format '{{.Names}}' | grep -qx "$cname"; then
    record "removing db container ${cname}"
    docker rm -f "$cname" >>"${VERIFY_OUT}/db.log" 2>&1 || true
  fi
fi
record "teardown complete"
exit 0