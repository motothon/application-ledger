#!/usr/bin/env bash
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
VERIFY_SKILL="$(cd "${SCRIPT_DIR}/.." && pwd)"
VERIFY_ROOT="$(cd "${VERIFY_SKILL}/../../.." && pwd)"

export VERIFY_SKILL VERIFY_ROOT VERIFY_OUT="${VERIFY_OUT:-${VERIFY_ROOT}/verification-artifacts/_cleanup}"
export VERIFY_STATE_FILE="${VERIFY_STATE_FILE:-${VERIFY_OUT}/state.json}"

# shellcheck source=lib/common.sh
source "${SCRIPT_DIR}/lib/common.sh"

rm -rf "${VERIFY_ROOT}/verification-artifacts/_doctor" \
  "${VERIFY_ROOT}/verification-artifacts/_cleanup" \
  "${VERIFY_ROOT}/verification-artifacts/_selftest" 2>/dev/null || true

if [[ -f "$VERIFY_STATE_FILE" ]]; then
  "${SCRIPT_DIR}/teardown.sh" || true
fi

# temp dirs from selftest
rm -rf /tmp/verify-al-selftest-* 2>/dev/null || true
exit 0