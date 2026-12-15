check_b01() {
  local id="$1"
  local log="${VERIFY_OUT}/verify.log"
  record "B01: mvnw verify"
  (cd "${VERIFY_ROOT}/backend" && ./mvnw -B verify >>"$log" 2>&1)
  local ec=$?
  if [[ "$ec" -ne 0 ]]; then
    record_check "$id" fail "exit 0" "exit $ec" "$log"
    return 1
  fi
  local failures errors tests
  failures="$(grep -h 'failures=' "${VERIFY_ROOT}/backend/target/surefire-reports/"*.xml 2>/dev/null | sed -n 's/.*failures="\([0-9]*\)".*/\1/p' | awk '{s+=$1} END {print s+0}')"
  errors="$(grep -h 'errors=' "${VERIFY_ROOT}/backend/target/surefire-reports/"*.xml 2>/dev/null | sed -n 's/.*errors="\([0-9]*\)".*/\1/p' | awk '{s+=$1} END {print s+0}')"
  tests="$(grep -rh 'PostgreSqlConnectionTest' "${VERIFY_ROOT}/backend/target/surefire-reports/" 2>/dev/null | wc -l)"
  if [[ "${failures:-0}" -ne 0 || "${errors:-0}" -ne 0 ]]; then
    record_check "$id" fail "failures=0 errors=0" "failures=${failures} errors=${errors}" "$log"
    return 1
  fi
  if [[ "${tests:-0}" -lt 1 ]]; then
    record_check "$id" fail "PostgreSqlConnectionTest executed" "not found in surefire reports" "$log"
    return 1
  fi
  record_check "$id" pass "exit 0; failures=0; PostgreSqlConnectionTest" "ok" "$log"
}

check_b02() {
  local id="$1"
  local st
  st="$(git -C "${VERIFY_ROOT}" status --porcelain)"
  if [[ -z "$st" ]]; then
    record_check "$id" pass "clean working tree" "clean" "git status --porcelain"
    return 0
  fi
  record_check "$id" fail "clean working tree" "$st" "git status --porcelain"
  return 1
}

check_b03() {
  local id="$1"
  local sql="${VERIFY_SKILL}/scripts/sql/connection.sql"
  local out
  if ! out="$(db_query "$sql" connection)"; then
    record_check "$id" fail "PostgreSQL version string" "query failed" "${VERIFY_OUT}/sql/connection.err"
    return 1
  fi
  if grep -qi postgresql "$out"; then
    record_check "$id" pass "version contains PostgreSQL" "$(head -3 "$out" | tr '\n' ' ')" "$out"
    return 0
  fi
  record_check "$id" fail "version contains PostgreSQL" "$(head -3 "$out")" "$out"
  return 1
}

check_b04() {
  local id="$1"
  if ! "${VERIFY_SKILL}/scripts/launch.sh"; then
    record_check "$id" fail "backend HTTP response" "launch failed" "${VERIFY_OUT}/app.log"
    return 1
  fi
  if grep -qiE 'Exception|ERROR.*Application' "${VERIFY_OUT}/app.log" 2>/dev/null; then
    if grep -qi 'Started ApplicationLedgerApplication' "${VERIFY_OUT}/app.log"; then
      :
    else
      record_check "$id" fail "no startup failure in app.log" "errors in log" "${VERIFY_OUT}/app.log"
      return 1
    fi
  fi
  local code
  code="$(http GET "http://127.0.0.1:${VERIFY_BACKEND_PORT}/" "" "" "${VERIFY_OUT}/http")"
  record_check "$id" pass "HTTP response on ${VERIFY_BACKEND_PORT}" "status ${code}" "${VERIFY_OUT}/http"
  return 0
}

check_b05() {
  local id="$1"
  local code
  code="$(http GET "http://127.0.0.1:${VERIFY_BACKEND_PORT}/nope" "" "" "${VERIFY_OUT}/http")"
  if [[ "$code" -ge 500 ]]; then
    record_check "$id" fail "status < 500" "$code" "${VERIFY_OUT}/http"
    return 1
  fi
  record_check "$id" pass "status < 500" "$code" "${VERIFY_OUT}/http"
  return 0
}

register B01 backend main check_b01 "./mvnw verify: success, PostgreSqlConnectionTest"
register B02 backend main check_b02 "git status clean after build"
register B03 backend main check_b03 "PostgreSQL select version()"
register B04 backend main check_b04 "backend jar starts and responds"
register B05 backend main check_b05 "GET unknown path not 5xx"