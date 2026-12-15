#!/usr/bin/env bash
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
VERIFY_SKILL="$(cd "${SCRIPT_DIR}/.." && pwd)"
VERIFY_ROOT="$(cd "${VERIFY_SKILL}/../../.." && pwd)"

SUITE="all"
BACKEND_PORT=""
FRONTEND_PORT=""
OUT_DIR=""

usage() {
  echo "Usage: $0 [--suite all|backend|frontend|safety|build] [--port N] [--frontend-port N] [--out DIR]" >&2
}

while [[ $# -gt 0 ]]; do
  case "$1" in
    --suite) SUITE="$2"; shift 2 ;;
    --port) BACKEND_PORT="$2"; shift 2 ;;
    --frontend-port) FRONTEND_PORT="$2"; shift 2 ;;
    --out) OUT_DIR="$2"; shift 2 ;;
    -h|--help) usage; exit 0 ;;
    *) echo "unknown arg: $1" >&2; exit 2 ;;
  esac
done

sha="$(git -C "${VERIFY_ROOT}" rev-parse HEAD)"
sha7="$(git -C "${VERIFY_ROOT}" rev-parse --short=7 HEAD)"
ts="$(date +%Y%m%dT%H%M%S)"
if [[ -z "$OUT_DIR" ]]; then
  OUT_DIR="${VERIFY_ROOT}/verification-artifacts/${ts}-${sha7}"
fi
mkdir -p "$OUT_DIR" "${OUT_DIR}/http"

export VERIFY_SKILL VERIFY_ROOT VERIFY_OUT="$OUT_DIR"
export VERIFY_STATE_FILE="${OUT_DIR}/state.json"
export VERIFY_POLICY_FILE="${VERIFY_SKILL}/policy.json"

# shellcheck source=lib/common.sh
source "${SCRIPT_DIR}/lib/common.sh"
init_state_file

STARTED_AT="$(date -Iseconds)"

if [[ -n "$BACKEND_PORT" ]]; then
  validate_port_choice "$BACKEND_PORT" "backend --port" >&2 || exit 2
fi
if [[ -n "$FRONTEND_PORT" ]]; then
  validate_port_choice "$FRONTEND_PORT" "frontend --frontend-port" >&2 || exit 2
fi

if [[ -z "$BACKEND_PORT" ]]; then
  BACKEND_PORT="$(pick_free_port)"
fi
if [[ -z "$FRONTEND_PORT" ]]; then
  FRONTEND_PORT="$(pick_free_port)"
  while [[ "$FRONTEND_PORT" == "$BACKEND_PORT" ]] || port_listening "$FRONTEND_PORT"; do
    FRONTEND_PORT=$((FRONTEND_PORT + 1))
    if ! port_in_range "$FRONTEND_PORT" || port_forbidden "$FRONTEND_PORT"; then
      FRONTEND_PORT="$(pick_free_port)"
      [[ "$FRONTEND_PORT" != "$BACKEND_PORT" ]] && break
    fi
  done
fi

validate_port_choice "$BACKEND_PORT" backend >&2 || exit 2
validate_port_choice "$FRONTEND_PORT" frontend >&2 || exit 2

export VERIFY_BACKEND_PORT="$BACKEND_PORT"
export VERIFY_FRONTEND_PORT="$FRONTEND_PORT"

: >"${OUT_DIR}/checks.tsv"
: >"${OUT_DIR}/verify.log"
record "run.sh suite=${SUITE} backend=${BACKEND_PORT} frontend=${FRONTEND_PORT}"

if ! VERIFY_OUT="$OUT_DIR" "${SCRIPT_DIR}/doctor.sh" >>"${OUT_DIR}/doctor.txt" 2>&1; then
  cat "${OUT_DIR}/doctor.txt"
  exit 2
fi

set +e
eval "$("${SCRIPT_DIR}/db-up.sh")"
db_ec=$?
set -e
if [[ "$db_ec" -ne 0 ]]; then
  "${SCRIPT_DIR}/teardown.sh" || true
  exit 1
fi

_check_registry=()
for f in "${SCRIPT_DIR}"/checks.d/*.sh; do
  # shellcheck source=/dev/null
  source "$f"
done

RUN_FAILURES=0
DESC_LINES=()
METHOD_LINES=()

run_registered_checks() {
  local when="$1"
  local id suite phase func desc
  for entry in "${_check_registry[@]}"; do
    IFS='|' read -r id suite phase func desc <<<"$entry"
    [[ "$phase" == "$when" ]] || continue
    _suite_matches "$suite" "$SUITE" || continue
    DESC_LINES+=("${id}|${desc}")
    METHOD_LINES+=("${id}|${func}")
    record "check ${id} (${func})"
    set +e
    if ! "$func" "$id"; then
      RUN_FAILURES=$((RUN_FAILURES + 1))
    fi
    set -e
  done
}

run_registered_checks "main"

set +e
"${SCRIPT_DIR}/teardown.sh"
set -e

run_registered_checks "post-teardown"

{
  printf '%s\n' "${DESC_LINES[@]}"
} >"${OUT_DIR}/.desc-lines"
{
  printf '%s\n' "${METHOD_LINES[@]}"
} >"${OUT_DIR}/.method-lines"
python3 - "$OUT_DIR" "$sha" "$STARTED_AT" "$SUITE" "$BACKEND_PORT" "$FRONTEND_PORT" "$VERIFY_DB_PORT" <<'PY'
import json, sys
out, sha, started, suite, bp, fp, dbp = sys.argv[1:8]
desc, methods = {}, {}
for line in open(f"{out}/.desc-lines"):
    line = line.rstrip("\n")
    if not line:
        continue
    cid, _, d = line.partition("|")
    desc[cid] = d
for line in open(f"{out}/.method-lines"):
    line = line.rstrip("\n")
    if not line:
        continue
    cid, _, m = line.partition("|")
    methods[cid] = m
meta = {
    "sha": sha,
    "startedAt": started,
    "commands": ["doctor.sh", f"run.sh --suite {suite}"],
    "ports": {"backend": int(bp), "frontend": int(fp), "db": int(dbp)},
    "descriptions": desc,
    "methods": methods,
}
json.dump(meta, open(f"{out}/run-meta.json", "w"), ensure_ascii=False, indent=2)
PY

export VERIFY_OUT
python3 "${SCRIPT_DIR}/report-gen.py"

if [[ "$RUN_FAILURES" -gt 0 ]]; then
  exit 1
fi
exit 0