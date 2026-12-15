check_f01() {
  local id="$1"
  local log="${VERIFY_OUT}/frontend-build.log"
  : >"$log"
  record "F01: frontend ci/typecheck/build"
  rm -rf "${VERIFY_ROOT}/frontend/.next"
  (cd "${VERIFY_ROOT}/frontend" && npm ci >>"$log" 2>&1 && npm run typecheck >>"$log" 2>&1 && npm run build >>"$log" 2>&1)
  local ec=$?
  if [[ "$ec" -ne 0 ]]; then
    record_check "$id" fail "npm ci/typecheck/build exit 0" "exit $ec" "$log"
    return 1
  fi
  record_check "$id" pass "npm ci/typecheck/build" "ok" "$log"
  return 0
}

check_f02() {
  local id="$1"
  local expected
  expected="$(policy_heading)"
  if ! "${VERIFY_SKILL}/scripts/frontend-up.sh"; then
    record_check "$id" fail "GET / 200 and h1 exact" "frontend failed to start" "${VERIFY_OUT}/frontend.log"
    return 1
  fi
  sleep 1
  local code body_base
  body_base="frontend-root"
  code="$(http GET "http://127.0.0.1:${VERIFY_FRONTEND_PORT}/" "" "" "${VERIFY_OUT}/http" "$body_base")"
  local body="${VERIFY_OUT}/http/${body_base}.body"
  if [[ "$code" != "200" ]]; then
    record_check "$id" fail "200" "$code" "$body"
    return 1
  fi
  local actual
  actual="$(python3 - "$body" <<'PY'
import re, sys
html = open(sys.argv[1]).read()
m = re.search(r"<h1[^>]*>([^<]*)</h1>", html, re.I | re.S)
print(m.group(1).strip() if m else "")
PY
)"
  if [[ "$actual" == "$expected" ]]; then
    record_check "$id" pass "$expected" "$actual" "$body"
    return 0
  fi
  record_check "$id" fail "$expected" "$actual" "$body"
  return 1
}

register F01 frontend main check_f01 "npm ci, typecheck, build"
register F02 frontend main check_f02 "frontend h1 heading exact match"