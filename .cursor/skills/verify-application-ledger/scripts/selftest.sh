#!/usr/bin/env bash
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
VERIFY_SKILL="$(cd "${SCRIPT_DIR}/.." && pwd)"
VERIFY_ROOT="$(cd "${VERIFY_SKILL}/../../.." && pwd)"
SELFTEST_ROOT="${VERIFY_ROOT}/verification-artifacts/_selftest"
mkdir -p "$SELFTEST_ROOT"
LOG="${SELFTEST_ROOT}/selftest.txt"
: >"$LOG"

log() { echo "$1" | tee -a "$LOG"; }
fail() { log "FAIL: $1"; exit 1; }
ok() { log "OK: $1"; }

export VERIFY_SKILL VERIFY_ROOT
# shellcheck source=lib/common.sh
source "${SCRIPT_DIR}/lib/common.sh"

copy_repo() {
  local dest="$1"
  rm -rf "$dest"
  mkdir -p "$dest"
  tar -C "$VERIFY_ROOT" \
    --exclude=./verification-artifacts \
    --exclude=./frontend/node_modules \
    --exclude=./frontend/.next \
    --exclude=./backend/target \
    --exclude=./.git \
    -cf - . | tar -C "$dest" -xf -
  git -C "$dest" init -q
  git -C "$dest" add -A
  git -C "$dest" \
    -c user.name="verify-application-ledger-selftest" \
    -c user.email="verify-selftest@local.invalid" \
    commit -q -m "selftest snapshot"
}

log "=== selftest verify-application-ledger ==="

# (b) expect_status / expect_json mismatch detection
TMP_OUT="${SELFTEST_ROOT}/helpers"
mkdir -p "$TMP_OUT/http"
export VERIFY_OUT="$TMP_OUT"
: >"${TMP_OUT}/checks.tsv"
if expect_status TST 200 404 "${TMP_OUT}/x" 2>/dev/null; then
  fail "expect_status should fail on mismatch"
fi
ok "expect_status detects mismatch"
echo '{"a":"b"}' >"${TMP_OUT}/sample.json"
if expect_json TST "${TMP_OUT}/sample.json" a wrong 2>/dev/null; then
  fail "expect_json should fail on mismatch"
fi
ok "expect_json detects mismatch"

# (d) run.sh rejects bad ports
for p in 8080 4813 3000; do
  set +e
  "${SCRIPT_DIR}/run.sh" --suite safety --port "$p" --out "${SELFTEST_ROOT}/bad-port-${p}" >>"$LOG" 2>&1
  ec=$?
  set -e
  [[ "$ec" -eq 2 ]] || fail "run.sh --port $p expected exit 2 got $ec"
done
busy="$(pick_free_port)"
python3 -c "import socket,time;s=socket.socket();s.setsockopt(1,15,1);s.bind(('127.0.0.1',$busy));s.listen();time.sleep(300)" &
holder=$!
sleep 0.3
set +e
"${SCRIPT_DIR}/run.sh" --suite safety --port "$busy" --out "${SELFTEST_ROOT}/bad-port-busy" >>"$LOG" 2>&1
ec=$?
set -e
kill "$holder" 2>/dev/null; wait "$holder" 2>/dev/null || true
[[ "$ec" -eq 2 ]] || fail "run.sh in-use port expected exit 2 got $ec"
ok "run.sh rejects forbidden/in-use ports (exit 2)"

# (a) wrong heading in policy → F02 fail
WORKDIR="/tmp/verify-al-selftest-$(date +%s)"
copy_repo "$WORKDIR"
trap 'rm -rf "$WORKDIR"' EXIT
python3 - <<PY
import json
p = "${WORKDIR}/.cursor/skills/verify-application-ledger/policy.json"
d = json.load(open(p))
d["heading"] = "申請受付台帳X"
json.dump(d, open(p, "w"), ensure_ascii=False, indent=2)
PY
set +e
"${WORKDIR}/.cursor/skills/verify-application-ledger/scripts/run.sh" --suite frontend --out "${WORKDIR}/verification-artifacts/selftest-wrong-policy" >>"$LOG" 2>&1
ec=$?
set -e
[[ "$ec" -eq 1 ]] || fail "wrong policy heading: expected run exit 1 got $ec"
grep $'F02\tfail' "${WORKDIR}/verification-artifacts/selftest-wrong-policy/checks.tsv" >/dev/null || fail "F02 should fail on wrong policy heading"
ok "wrong policy heading fails F02"

# (a) temp page wrong h1
python3 - <<PY
import json
p = "${WORKDIR}/.cursor/skills/verify-application-ledger/policy.json"
d = json.load(open(p))
d["heading"] = "申請受付台帳"
json.dump(d, open(p, "w"), ensure_ascii=False, indent=2)
PY
sed -i 's/申請受付台帳/申請受付台帳X/' "${WORKDIR}/frontend/src/app/page.tsx"
set +e
"${WORKDIR}/.cursor/skills/verify-application-ledger/scripts/run.sh" --suite frontend --out "${WORKDIR}/verification-artifacts/selftest-wrong-page" >>"$LOG" 2>&1
ec=$?
set -e
[[ "$ec" -eq 1 ]] || fail "wrong page h1: expected exit 1 got $ec"
grep $'F02\tfail' "${WORKDIR}/verification-artifacts/selftest-wrong-page/checks.tsv" >/dev/null || fail "F02 fail on wrong page"
ok "wrong page h1 fails F02"

# (c) dirty tree fails B02
WORKDIR="/tmp/verify-al-selftest-dirty-$(date +%s)"
copy_repo "$WORKDIR"
echo x >>"${WORKDIR}/README.md"
set +e
"${WORKDIR}/.cursor/skills/verify-application-ledger/scripts/run.sh" --suite backend --out "${WORKDIR}/verification-artifacts/selftest-dirty" >>"$LOG" 2>&1
ec=$?
set -e
[[ "$ec" -eq 1 ]] || fail "dirty tree expected exit 1 got $ec"
grep $'B02\tfail' "${WORKDIR}/verification-artifacts/selftest-dirty/checks.tsv" >/dev/null || fail "B02 fail on dirty tree"
ok "dirty tracked file fails B02"

# (e) teardown leaves unrelated sleep + postgres container
WORKDIR2="/tmp/verify-al-selftest-teardown-$(date +%s)"
copy_repo "$WORKDIR2"
sleep 600 &
sleep_pid=$!
decoy="verify-al-decoy-$$"
docker run -d --name "$decoy" -e POSTGRES_PASSWORD=x postgres:16-alpine >/dev/null
set +e
"${WORKDIR2}/.cursor/skills/verify-application-ledger/scripts/run.sh" --suite safety --out "${WORKDIR2}/verification-artifacts/selftest-teardown" >>"$LOG" 2>&1
set -e
kill -0 "$sleep_pid" 2>/dev/null || fail "unrelated sleep should survive teardown"
docker ps -a --format '{{.Names}}' | grep -qx "$decoy" || fail "decoy postgres should survive teardown"
kill "$sleep_pid" 2>/dev/null; wait "$sleep_pid" 2>/dev/null || true
docker rm -f "$decoy" >/dev/null 2>&1 || true
rm -rf "$WORKDIR2"
ok "teardown does not kill unrelated sleep or decoy container"

log "selftest complete"
exit 0
