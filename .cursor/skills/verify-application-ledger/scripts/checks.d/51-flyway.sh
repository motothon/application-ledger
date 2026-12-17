_flyway_psql() {
  PGPASSWORD="${VERIFY_DB_PASSWORD}" psql -h 127.0.0.1 -p "${VERIFY_DB_PORT}" -U "${VERIFY_DB_USER}" -d "${VERIFY_DB_NAME}" \
    -v ON_ERROR_STOP=1 "$@"
}

_flyway_expect_fail() {
  local sql="$1"
  set +e
  _flyway_psql -c "$sql" >>"${VERIFY_OUT}/flyway-reject.log" 2>&1
  local ec=$?
  set -e
  echo "$ec"
}

check_fly_01() {
  local id="$1"
  local migration="${VERIFY_ROOT}/backend/src/main/resources/db/migration/V1__create_application_tables.sql"
  if [[ -f "$migration" ]]; then
    record_check "$id" pass "Flyway migration present" "found" "$migration"
    return 0
  fi
  record_check "$id" fail "Flyway migration present" "missing" "$migration"
  return 1
}

check_fly_02() {
  local id="$1"
  local sql="${VERIFY_SKILL}/scripts/sql/flyway-history.sql"
  local out
  if ! out="$(db_query "$sql" flyway-history)"; then
    record_check "$id" fail "flyway_schema_history query" "failed" "${VERIFY_OUT}/sql/flyway-history.err"
    return 1
  fi
  if ! grep -qi 'create application tables' "$out"; then
    record_check "$id" fail "V1 migration recorded" "description not found" "$out"
    return 1
  fi
  if ! grep -qE '\|[[:space:]]*t[[:space:]]*$' "$out"; then
    record_check "$id" fail "V1 migration success=true" "not found" "$out"
    return 1
  fi
  record_check "$id" pass "flyway_schema_history has V1 success" "ok" "$out"
  return 0
}

check_fly_03() {
  local id="$1"
  local sql="${VERIFY_SKILL}/scripts/sql/flyway-tables.sql"
  local out
  if ! out="$(db_query "$sql" flyway-tables)"; then
    record_check "$id" fail "applications/status_histories exist" "query failed" "${VERIFY_OUT}/sql/flyway-tables.err"
    return 1
  fi
  if ! grep -q applications "$out" || ! grep -q status_histories "$out"; then
    record_check "$id" fail "both tables listed" "missing" "$out"
    return 1
  fi
  record_check "$id" pass "applications and status_histories exist" "ok" "$out"
  return 0
}

check_fly_04() {
  local id="$1"
  local log="${VERIFY_OUT}/flyway-reject.log"
  : >"$log"
  local ec base_ts
  base_ts="$(date +%s)"
  _flyway_psql -c "INSERT INTO applications (application_no, applicant_name, title, body, status, version, created_at, updated_at) VALUES ('A-${base_ts}01', 'verify', 'title', 'body', 'RECEIVED', 1, TIMESTAMPTZ '2025-01-01T00:00:00Z', TIMESTAMPTZ '2025-01-01T00:00:00Z');" >>"$log" 2>&1
  ec="$(_flyway_expect_fail "INSERT INTO applications (application_no, applicant_name, title, body, status, version, created_at, updated_at) VALUES ('A-${base_ts}02', 'verify', 'title', 'body', 'NOT_A_STATUS', 1, TIMESTAMPTZ '2025-01-01T00:00:00Z', TIMESTAMPTZ '2025-01-01T00:00:00Z');")"
  if [[ "$ec" -eq 0 ]]; then
    record_check "$id" fail "invalid applications.status rejected" "insert succeeded" "$log"
    return 1
  fi
  ec="$(_flyway_expect_fail "INSERT INTO status_histories (application_id, from_status, to_status, changed_by, reason, changed_at) VALUES (999999, NULL, 'RECEIVED', 'verify', NULL, TIMESTAMPTZ '2025-01-01T00:00:00Z');")"
  if [[ "$ec" -eq 0 ]]; then
    record_check "$id" fail "missing application_id rejected" "insert succeeded" "$log"
    return 1
  fi
  ec="$(_flyway_expect_fail "INSERT INTO status_histories (application_id, from_status, to_status, changed_by, reason, changed_at) VALUES (1, NULL, 'RETURNED', 'verify', '   ', TIMESTAMPTZ '2025-01-01T00:00:00Z');")"
  if [[ "$ec" -eq 0 ]]; then
    record_check "$id" fail "RETURNED with blank reason rejected" "insert succeeded" "$log"
    return 1
  fi
  record_check "$id" pass "constraint violations rejected on INSERT" "non-zero exit" "$log"
  return 0
}

register FLY01 db none check_fly_01 "Flyway migration file under backend/src/main/resources/db/migration"
register FLY02 db backend check_fly_02 "flyway_schema_history records successful V1 migration"
register FLY03 db backend check_fly_03 "applications and status_histories tables exist"
register FLY04 db backend check_fly_04 "invalid status/FK/RETURNED reason INSERT rejected"
