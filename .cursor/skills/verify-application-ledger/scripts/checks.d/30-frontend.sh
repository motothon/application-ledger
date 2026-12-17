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
  sleep 1
  local code body_base
  body_base="frontend-root"
  code="$(http GET "http://127.0.0.1:${VERIFY_FRONTEND_PORT}/" "" "" "${VERIFY_OUT}/http" "$body_base")"
  local headers="${VERIFY_OUT}/http/${body_base}.headers"
  local location
  location="$(grep -i '^location:' "$headers" 2>/dev/null | head -1 | tr -d '\r' || true)"
  if [[ "$code" == "307" && "$location" == *"/login"* ]]; then
    record_check "$id" pass "307 to /login" "$code $location" "$headers"
    return 0
  fi
  record_check "$id" fail "307 to /login" "$code $location" "$headers"
  return 1
}

register F01 frontend none check_f01 "npm ci, typecheck, build"
register F02 frontend frontend check_f02 "unauthenticated / redirects to login"
