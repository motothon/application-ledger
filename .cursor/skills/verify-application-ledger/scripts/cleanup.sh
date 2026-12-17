#!/usr/bin/env bash
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
VERIFY_SKILL="$(cd "${SCRIPT_DIR}/.." && pwd)"
VERIFY_ROOT="$(cd "${VERIFY_SKILL}/../../.." && pwd)"

export VERIFY_SKILL VERIFY_ROOT

shopt -s nullglob
for state_file in "${VERIFY_ROOT}"/verification-artifacts/*/state.json; do
  [[ -f "$state_file" ]] || continue
  VERIFY_OUT="$(dirname "$state_file")"
  export VERIFY_OUT VERIFY_STATE_FILE="$state_file"
  "${SCRIPT_DIR}/teardown.sh" || true
done
shopt -u nullglob

rm -rf "${VERIFY_ROOT}/verification-artifacts/_doctor" \
  "${VERIFY_ROOT}/verification-artifacts/_selftest" 2>/dev/null || true
rm -rf /tmp/verify-al-selftest-* 2>/dev/null || true
exit 0
