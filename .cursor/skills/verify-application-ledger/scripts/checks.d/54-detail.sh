json_assert() {
  local file="$1"
  local expr="$2"
  python3 - "$file" "$expr" <<'PY'
import json, sys
path, expr = sys.argv[1], sys.argv[2]
with open(path, encoding="utf-8") as f:
    data = json.load(f)
try:
    exec(expr, {"data": data})
except AssertionError as e:
    print(e or "assertion failed")
    sys.exit(1)
PY
}

content_type_has() {
  local headers="$1"
  local expected="$2"
  local actual
  actual="$(grep -i '^content-type:' "$headers" | head -1 | tr -d '\r' | tr '[:upper:]' '[:lower:]')"
  [[ "$actual" == *"$expected"* ]]
}

reset_application_tables() {
  local tag="$1"
  local sql="${VERIFY_OUT}/reset-${tag}.sql"
  cat >"$sql" <<'SQL'
TRUNCATE status_histories, applications RESTART IDENTITY;
ALTER SEQUENCE application_no_seq RESTART WITH 1;
SQL
  db_query "$sql" "reset-${tag}" >/dev/null
}

check_dtl_01() {
  local id="$1"
  local code body headers app_id
  if ! reset_application_tables "$id"; then
    record_check "$id" fail "tables reset" "failed" "${VERIFY_OUT}/sql/reset-${id}.err"
    return 1
  fi
  local req_headers="${VERIFY_OUT}/dtl01.req.headers"
  local req_body="${VERIFY_OUT}/dtl01.req.json"
  printf 'Content-Type: application/json\nX-Operator-Name: registrar\n' >"$req_headers"
  printf '%s' '{"applicantName":"申請者","title":"題名","body":"詳細の本文"}' >"$req_body"
  code="$(http POST "http://127.0.0.1:${VERIFY_BACKEND_PORT}/applications" "$req_headers" "$req_body" "${VERIFY_OUT}/http" dtl01-create)"
  body="${VERIFY_OUT}/http/dtl01-create.body"
  if [[ "$code" != "201" ]]; then
    record_check "$id" fail "201 create for detail" "$code" "$body"
    return 1
  fi
  app_id="$(python3 - "$body" <<'PY'
import json, sys
print(json.load(open(sys.argv[1], encoding="utf-8"))["id"])
PY
)"
  local sql="${VERIFY_OUT}/dtl01-history.sql"
  cat >"$sql" <<SQL
INSERT INTO status_histories
  (application_id, from_status, to_status, changed_by, reason, changed_at)
SELECT id, 'RECEIVED', 'IN_REVIEW', '別の人', NULL, created_at
FROM applications WHERE id = ${app_id};
INSERT INTO status_histories
  (application_id, from_status, to_status, changed_by, reason, changed_at)
SELECT id, 'RECEIVED', 'APPROVED', '過去の人', NULL, created_at - interval '1 day'
FROM applications WHERE id = ${app_id};
SQL
  if ! db_query "$sql" dtl01-history >/dev/null; then
    record_check "$id" fail "seed history" "failed" "${VERIFY_OUT}/sql/dtl01-history.err"
    return 1
  fi
  code="$(http GET "http://127.0.0.1:${VERIFY_BACKEND_PORT}/applications/${app_id}" "" "" "${VERIFY_OUT}/http" dtl01)"
  body="${VERIFY_OUT}/http/dtl01.body"
  headers="${VERIFY_OUT}/http/dtl01.headers"
  if [[ "$code" != "200" ]]; then
    record_check "$id" fail "200 detail" "$code" "$body"
    return 1
  fi
  if ! content_type_has "$headers" "application/json"; then
    record_check "$id" fail "application/json" "content-type mismatch" "$headers"
    return 1
  fi
  if ! json_assert "$body" '
from datetime import datetime
def parse(value):
    return datetime.fromisoformat(value.replace("Z", "+00:00"))
assert data["body"] == "詳細の本文"
assert len(data["history"]) == 3
assert data["history"][0]["toStatus"] == "APPROVED"
assert data["history"][1]["fromStatus"] is None
assert data["history"][1]["toStatus"] == "RECEIVED"
assert data["history"][1]["changedBy"] == "registrar"
assert data["history"][1]["reason"] is None
assert data["history"][2]["toStatus"] == "IN_REVIEW"
assert data["history"][1]["id"] < data["history"][2]["id"]
assert parse(data["history"][0]["changedAt"]) < parse(data["history"][1]["changedAt"])
assert parse(data["history"][1]["changedAt"]) == parse(data["history"][2]["changedAt"])
'; then
    record_check "$id" fail "body and history order" "json mismatch" "$body"
    return 1
  fi
  record_check "$id" pass "detail body and history ordered by changedAt, then id" "ok" "$body"
  return 0
}

check_dtl_02() {
  local id="$1"
  local code body headers
  code="$(http GET "http://127.0.0.1:${VERIFY_BACKEND_PORT}/applications/999999" "" "" "${VERIFY_OUT}/http" dtl02)"
  body="${VERIFY_OUT}/http/dtl02.body"
  headers="${VERIFY_OUT}/http/dtl02.headers"
  if [[ "$code" != "404" ]]; then
    record_check "$id" fail "404" "$code" "$body"
    return 1
  fi
  if ! content_type_has "$headers" "application/problem+json"; then
    record_check "$id" fail "application/problem+json" "content-type mismatch" "$headers"
    return 1
  fi
  if ! json_assert "$body" '
assert data["status"] == 404
assert "errors" not in data
assert data.get("detail")
'; then
    record_check "$id" fail "ProblemDetail without errors" "json mismatch" "$body"
    return 1
  fi
  record_check "$id" pass "missing id is 404 application/problem+json" "ok" "$body"
  return 0
}

register DTL01 detail backend check_dtl_01 "GET /applications/{id} returns body and history order"
register DTL02 detail backend check_dtl_02 "unknown id is 404 ProblemDetail"
