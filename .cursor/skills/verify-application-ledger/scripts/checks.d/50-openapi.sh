check_oapi_01() {
  local id="$1"
  local spec="${VERIFY_ROOT}/openapi/openapi.yaml"
  if [[ -f "$spec" ]]; then
    record_check "$id" pass "openapi/openapi.yaml exists" "found" "$spec"
    return 0
  fi
  record_check "$id" fail "openapi/openapi.yaml exists" "missing" "$spec"
  return 1
}

check_oapi_02() {
  local id="$1"
  local log="${VERIFY_OUT}/openapi-backend-gen.log"
  record "OAPI02: backend OpenAPI generation"
  rm -rf "${VERIFY_ROOT}/backend/target/generated-sources/openapi"
  (cd "${VERIFY_ROOT}/backend" && ./mvnw -B -q generate-sources >>"$log" 2>&1)
  local ec=$?
  if [[ "$ec" -ne 0 ]]; then
    record_check "$id" fail "mvnw generate-sources exit 0" "exit $ec" "$log"
    return 1
  fi
  local api_file="${VERIFY_ROOT}/backend/target/generated-sources/openapi/src/main/java/com/motothon/applicationledger/api/DefaultApi.java"
  if [[ ! -f "$api_file" ]]; then
    record_check "$id" fail "generated DefaultApi.java under target/" "not found" "$log"
    return 1
  fi
  if git -C "${VERIFY_ROOT}" ls-files --error-unmatch "$api_file" >/dev/null 2>&1; then
    record_check "$id" fail "generated API not tracked by git" "tracked" "$api_file"
    return 1
  fi
  if git -C "${VERIFY_ROOT}" status --porcelain -- "$api_file" | grep -q .; then
    record_check "$id" fail "generated API not in git status" "dirty" "git status"
    return 1
  fi
  record_check "$id" pass "generated under target/; not committed" "ok" "$api_file"
  return 0
}

check_oapi_03() {
  local id="$1"
  local log="${VERIFY_OUT}/openapi-frontend-check.log"
  record "OAPI03: frontend schema.d.ts regen diff"
  (cd "${VERIFY_ROOT}/frontend" && npm run check:api >>"$log" 2>&1)
  local ec=$?
  if [[ "$ec" -ne 0 ]]; then
    record_check "$id" fail "npm run check:api exit 0" "exit $ec" "$log"
    return 1
  fi
  record_check "$id" pass "schema.d.ts matches OpenAPI" "ok" "$log"
  return 0
}

check_oapi_04() {
  local id="$1"
  local schema="${VERIFY_ROOT}/frontend/src/api/schema.d.ts"
  local backup="${VERIFY_OUT}/schema.d.ts.bak"
  local log="${VERIFY_OUT}/openapi-tamper.log"
  cp "$schema" "$backup"
  echo "// verify tamper" >>"$schema"
  set +e
  (cd "${VERIFY_ROOT}/frontend" && npm run check:api >>"$log" 2>&1)
  local ec=$?
  set -e
  mv "$backup" "$schema"
  if [[ "$ec" -eq 0 ]]; then
    record_check "$id" fail "tampered schema fails check:api" "exit 0" "$log"
    return 1
  fi
  record_check "$id" pass "tampered schema fails check:api" "exit $ec" "$log"
  return 0
}

register OAPI01 openapi none check_oapi_01 "openapi/openapi.yaml present"
register OAPI02 openapi none check_oapi_02 "backend API interfaces generated under target/ only"
register OAPI03 openapi none check_oapi_03 "frontend schema.d.ts in sync with OpenAPI"
register OAPI04 openapi none check_oapi_04 "manual edit to schema.d.ts fails check:api"