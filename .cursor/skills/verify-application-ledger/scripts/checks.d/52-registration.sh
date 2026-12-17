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

table_count() {
  local table="$1"
  local tag="$2"
  local sql="${VERIFY_OUT}/count-${tag}.sql"
  printf 'SELECT count(*) FROM %s;\n' "$table" >"$sql"
  local out
  out="$(db_query "$sql" "count-${tag}")" || return 1
  python3 - "$out" <<'PY'
import re, sys
text = open(sys.argv[1], encoding="utf-8").read()
nums = re.findall(r'(?m)^\s*(\d+)\s*$', text)
if not nums:
    sys.exit(1)
print(nums[-1])
PY
}

post_application() {
  local slug="$1"
  local operator="$2" # Keycloak のテストユーザー（applicant1、approver1、norole1）。空ならトークンなし
  local json="$3"
  local headers
  local body="${VERIFY_OUT}/${slug}.req.json"
  headers="$(auth_request_headers "$slug" "$operator")" || return 1
  printf '%s' "$json" >"$body"
  http POST "http://127.0.0.1:${VERIFY_BACKEND_PORT}/applications" "$headers" "$body" "${VERIFY_OUT}/http" "$slug"
}

check_reg_01() {
  local id="$1"
  local code body headers
  if ! reset_application_tables "$id"; then
    record_check "$id" fail "tables reset" "failed" "${VERIFY_OUT}/sql/reset-${id}.err"
    return 1
  fi
  code="$(post_application reg01 "applicant1" '{"applicantName":"山田 太郎","title":"出張申請","body":"本文です"}')"
  body="${VERIFY_OUT}/http/reg01.body"
  headers="${VERIFY_OUT}/http/reg01.headers"
  if [[ "$code" != "201" ]]; then
    record_check "$id" fail "201" "$code" "$body"
    return 1
  fi
  if ! content_type_has "$headers" "application/json"; then
    record_check "$id" fail "application/json" "content-type mismatch" "$headers"
    return 1
  fi
  if ! json_assert "$body" '
assert data["status"] == "RECEIVED"
assert data["applicationNo"] == "A-000001"
import re
assert re.fullmatch(r"A-[0-9]{6,}", data["applicationNo"])
assert data["applicantName"] == "山田 太郎"
assert data["title"] == "出張申請"
assert data["body"] == "本文です"
assert data["version"] == 0
assert data["createdAt"] == data["updatedAt"]
assert data["createdAt"].endswith("Z") or "+" in data["createdAt"] or "-" in data["createdAt"][10:]
assert len(data["history"]) == 1
h = data["history"][0]
assert h["fromStatus"] is None
assert h["toStatus"] == "RECEIVED"
assert h["changedBy"] == "申請 一郎"
assert h["reason"] is None
assert h["changedAt"] == data["createdAt"]
'; then
    record_check "$id" fail "ApplicationDetail RECEIVED history" "json mismatch" "$body"
    return 1
  fi
  local sql="${VERIFY_OUT}/reg01-db.sql"
  cat >"$sql" <<'SQL'
SELECT a.application_no || '|' || a.status || '|' ||
       coalesce(h.from_status, '<null>') || '|' || h.to_status || '|' || h.changed_by || '|' ||
       (SELECT count(*)::text FROM applications) || '|' ||
       (SELECT count(*)::text FROM status_histories)
FROM applications a
JOIN status_histories h ON h.application_id = a.id;
SQL
  local out
  if ! out="$(db_query "$sql" reg01-db)"; then
    record_check "$id" fail "db row" "query failed" "${VERIFY_OUT}/sql/reg01-db.err"
    return 1
  fi
  if ! grep -q 'A-000001|RECEIVED|<null>|RECEIVED|申請 一郎|1|1' "$out"; then
    record_check "$id" fail "one application and one history" "row mismatch" "$out"
    return 1
  fi
  record_check "$id" pass "201 RECEIVED, number, history, one row each" "ok" "$body"
  return 0
}

check_reg_02() {
  local id="$1"
  local before code body headers
  if ! reset_application_tables "$id"; then
    record_check "$id" fail "tables reset" "failed" "${VERIFY_OUT}/sql/reset-${id}.err"
    return 1
  fi
  before="$(table_count applications reg02-before)" || before="?"
  code="$(post_application reg02-blank "applicant1" '{"applicantName":"申請者","title":"   ","body":"本文"}')"
  body="${VERIFY_OUT}/http/reg02-blank.body"
  headers="${VERIFY_OUT}/http/reg02-blank.headers"
  if [[ "$code" != "400" ]]; then
    record_check "$id" fail "400" "$code" "$body"
    return 1
  fi
  if ! content_type_has "$headers" "application/problem+json"; then
    record_check "$id" fail "application/problem+json" "content-type mismatch" "$headers"
    return 1
  fi
  if ! json_assert "$body" '
fields = [e["field"] for e in data["errors"]]
assert "title" in fields
assert all(e.get("message") for e in data["errors"])
'; then
    record_check "$id" fail "errors include title" "json mismatch" "$body"
    return 1
  fi
  code="$(post_application reg02-long "applicant1" "$(python3 - <<'PY'
print('{"applicantName":"%s","title":"題","body":"本文"}' % ("a" * 101))
PY
)")"
  body="${VERIFY_OUT}/http/reg02-long.body"
  if [[ "$code" != "400" ]]; then
    record_check "$id" fail "400 for applicantName 101" "$code" "$body"
    return 1
  fi
  if ! json_assert "$body" '
fields = [e["field"] for e in data["errors"]]
assert "applicantName" in fields
'; then
    record_check "$id" fail "errors include applicantName" "json mismatch" "$body"
    return 1
  fi
  local after
  after="$(table_count applications reg02-after)" || after="?"
  if [[ "$before" != "0" || "$after" != "0" ]]; then
    record_check "$id" fail "no row on 400" "before=${before} after=${after}" "${VERIFY_OUT}/sql/count-reg02-after.out"
    return 1
  fi
  record_check "$id" pass "blank title and 101-char name are 400 with field, DB unchanged" "ok" "$body"
  return 0
}

check_reg_03() {
  local id="$1"
  local code body after
  if ! reset_application_tables "$id"; then
    record_check "$id" fail "tables reset" "failed" "${VERIFY_OUT}/sql/reset-${id}.err"
    return 1
  fi
  code="$(post_application reg03-none "" '{"applicantName":"申請者","title":"題","body":"本文"}')"
  body="${VERIFY_OUT}/http/reg03-none.body"
  if [[ "$code" != "401" ]]; then
    record_check "$id" fail "401 without token" "$code" "$body"
    return 1
  fi
  code="$(post_application reg03-approver "approver1" '{"applicantName":"申請者","title":"題","body":"本文"}')"
  body="${VERIFY_OUT}/http/reg03-approver.body"
  if [[ "$code" != "403" ]]; then
    record_check "$id" fail "403 approver1 cannot register" "$code" "$body"
    return 1
  fi
  code="$(post_application reg03-norole "norole1" '{"applicantName":"申請者","title":"題","body":"本文"}')"
  body="${VERIFY_OUT}/http/reg03-norole.body"
  if [[ "$code" != "403" ]]; then
    record_check "$id" fail "403 norole1 cannot register" "$code" "$body"
    return 1
  fi
  code="$(post_application reg03-bad-approver "approver1" '{"applicantName":"申請者","title":"   ","body":"本文"}')"
  body="${VERIFY_OUT}/http/reg03-bad-approver.body"
  if [[ "$code" != "403" ]]; then
    record_check "$id" fail "403 before the business 400 rules" "$code" "$body"
    return 1
  fi
  after="$(table_count applications reg03-after)" || after="?"
  if [[ "$after" != "0" ]]; then
    record_check "$id" fail "no row on 401 and 403" "count=${after}" "${VERIFY_OUT}/sql/count-reg03-after.out"
    return 1
  fi
  record_check "$id" pass "no token is 401; approver1 and norole1 are 403; nothing is stored" "ok" "$body"
  return 0
}

check_reg_04() {
  local id="$1"
  local code body
  if ! reset_application_tables "$id"; then
    record_check "$id" fail "tables reset" "failed" "${VERIFY_OUT}/sql/reset-${id}.err"
    return 1
  fi
  code="$(post_application reg04-max "applicant1" "$(python3 - <<'PY'
import json
print(json.dumps({
  "applicantName": "a" * 100,
  "title": "t" * 200,
  "body": "b" * 4000,
}, ensure_ascii=False))
PY
)")"
  body="${VERIFY_OUT}/http/reg04-max.body"
  if [[ "$code" != "201" ]]; then
    record_check "$id" fail "201 at exact max lengths" "$code" "$body"
    return 1
  fi
  if ! json_assert "$body" '
assert len(data["applicantName"]) == 100
assert len(data["title"]) == 200
assert len(data["body"]) == 4000
assert data["history"][0]["changedBy"] == "申請 一郎"
assert data["status"] == "RECEIVED"
'; then
    record_check "$id" fail "stored exact max lengths" "json mismatch" "$body"
    return 1
  fi
  record_check "$id" pass "applicantName 100, title 200, body 4000 are 201; operator is the token name" "ok" "$body"
  return 0
}

register REG01 registration backend check_reg_01 "POST /applications returns 201 RECEIVED with number and history"
register REG02 registration backend check_reg_02 "blank title and over-long name are 400 and do not insert"
register REG03 registration backend check_reg_03 "registration without token is 401; approver1 and norole1 are 403"
register REG04 registration backend check_reg_04 "exact max lengths of name, title, and body are 201"
