#!/usr/bin/env bash
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
VERIFY_SKILL="$(cd "${SCRIPT_DIR}/.." && pwd)"
VERIFY_ROOT="$(cd "${VERIFY_SKILL}/../../.." && pwd)"
VERIFY_OUT="${VERIFY_OUT:-${VERIFY_ROOT}/verification-artifacts/_doctor}"
mkdir -p "$VERIFY_OUT"

export VERIFY_SKILL VERIFY_ROOT VERIFY_OUT
# shellcheck source=lib/common.sh
source "${SCRIPT_DIR}/lib/common.sh"

DOCTOR_LOG="${VERIFY_OUT}/doctor.txt"
: >"$DOCTOR_LOG"

failures=0
note() { echo "$1" | tee -a "$DOCTOR_LOG"; }
fail() { note "FAIL: $1"; failures=$((failures + 1)); }
ok() { note "OK: $1"; }

note "=== verify-application-ledger doctor ==="
note "root: ${VERIFY_ROOT}"

if command -v java >/dev/null 2>&1; then
  ver="$(java -version 2>&1 | head -1)"
  if java -version 2>&1 | grep -qE 'version "25|openjdk version "25'; then
    ok "Java 25 ($ver)"
  else
    fail "Java 25 required ($ver)"
  fi
else
  fail "java not found"
fi

if command -v docker >/dev/null 2>&1 && docker info >/dev/null 2>&1; then
  ok "Docker available"
else
  fail "Docker not available"
fi

for cmd in curl git bash; do
  if command -v "$cmd" >/dev/null 2>&1; then
    ok "$cmd"
  else
    fail "$cmd not found"
  fi
done

if command -v node >/dev/null 2>&1; then
  nv="$(node -v)"
  if [[ "$nv" == v22* ]]; then
    ok "Node $nv"
  else
    fail "Node 22 required (got $nv)"
  fi
else
  fail "node not found"
fi

if command -v jq >/dev/null 2>&1; then
  ok "jq"
elif command -v python3 >/dev/null 2>&1; then
  ok "python3 (JSON)"
else
  fail "need jq or python3 for JSON"
fi

if [[ -x "${VERIFY_ROOT}/backend/mvnw" ]]; then
  ok "backend/mvnw executable"
else
  fail "backend/mvnw missing or not executable"
fi

if command -v psql >/dev/null 2>&1; then
  ok "psql"
else
  fail "psql not found (install postgresql-client)"
fi

if pick_free_port >/dev/null 2>&1; then
  ok "free port in $(policy_port_min)-$(policy_port_max)"
else
  fail "no free port in $(policy_port_min)-$(policy_port_max)"
fi

if [[ "$failures" -gt 0 ]]; then
  note "doctor unhealthy ($failures failure(s))"
  exit 2
fi
note "doctor healthy"
exit 0
