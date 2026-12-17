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
  local operator="$2"
  local json="$3"
  local headers="${VERIFY_OUT}/${slug}.req.headers"
  local body="${VERIFY_OUT}/${slug}.req.json"
  if [[ -n "$operator" ]]; then
    printf 'Content-Type: application/json\nX-Operator-Name: %s\n' "$operator" >"$headers"
  else
    printf 'Content-Type: application/json\n' >"$headers"
  fi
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
  code="$(post_application reg01 "検証担当" '{"applicantName":"山田 太郎","title":"出張申請","body":"本文です"}')"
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
assert h["changedBy"] == "検証担当"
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
  if ! grep -q 'A-000001|RECEIVED|<null>|RECEIVED|検証担当|1|1' "$out"; then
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
  code="$(post_application reg02-blank "operator" '{"applicantName":"申請者","title":"   ","body":"本文"}')"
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
  code="$(post_application reg02-long "operator" "$(python3 - <<'PY'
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
  local code body headers after
  if ! reset_application_tables "$id"; then
    record_check "$id" fail "tables reset" "failed" "${VERIFY_OUT}/sql/reset-${id}.err"
    return 1
  fi
  code="$(post_application reg03-missing "" '{"applicantName":"申請者","title":"題","body":"本文"}')"
  body="${VERIFY_OUT}/http/reg03-missing.body"
  headers="${VERIFY_OUT}/http/reg03-missing.headers"
  if [[ "$code" != "400" ]]; then
    record_check "$id" fail "400 missing operator" "$code" "$body"
    return 1
  fi
  if ! content_type_has "$headers" "application/problem+json"; then
    record_check "$id" fail "application/problem+json" "content-type mismatch" "$headers"
    return 1
  fi
  if ! json_assert "$body" '
fields = [e["field"] for e in data["errors"]]
assert "X-Operator-Name" in fields
'; then
    record_check "$id" fail "errors include X-Operator-Name" "json mismatch" "$body"
    return 1
  fi
  code="$(post_application reg03-blank "   " '{"applicantName":"申請者","title":"題","body":"本文"}')"
  body="${VERIFY_OUT}/http/reg03-blank.body"
  if [[ "$code" != "400" ]]; then
    record_check "$id" fail "400 blank operator" "$code" "$body"
    return 1
  fi
  code="$(post_application reg03-long "$(python3 -c 'print("o"*101)')" '{"applicantName":"申請者","title":"題","body":"本文"}')"
  body="${VERIFY_OUT}/http/reg03-long.body"
  if [[ "$code" != "400" ]]; then
    record_check "$id" fail "400 operator 101" "$code" "$body"
    return 1
  fi
  if ! json_assert "$body" '
fields = [e["field"] for e in data["errors"]]
assert "X-Operator-Name" in fields
'; then
    record_check "$id" fail "errors include X-Operator-Name for 101" "json mismatch" "$body"
    return 1
  fi
  after="$(table_count applications reg03-after)" || after="?"
  if [[ "$after" != "0" ]]; then
    record_check "$id" fail "no row on operator 400" "count=${after}" "${VERIFY_OUT}/sql/count-reg03-after.out"
    return 1
  fi
  record_check "$id" pass "missing, blank, and 101-char operator are 400" "ok" "$body"
  return 0
}

check_reg_04() {
  local id="$1"
  local code body
  if ! reset_application_tables "$id"; then
    record_check "$id" fail "tables reset" "failed" "${VERIFY_OUT}/sql/reset-${id}.err"
    return 1
  fi
  code="$(post_application reg04-max "$(python3 -c 'print("o"*100)')" "$(python3 - <<'PY'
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
assert len(data["history"][0]["changedBy"]) == 100
assert data["status"] == "RECEIVED"
'; then
    record_check "$id" fail "stored exact max lengths" "json mismatch" "$body"
    return 1
  fi
  record_check "$id" pass "applicantName 100, title 200, body 4000, operator 100 are 201" "ok" "$body"
  return 0
}

register REG01 registration backend check_reg_01 "POST /applications returns 201 RECEIVED with number and history"
register REG02 registration backend check_reg_02 "blank title and over-long name are 400 and do not insert"
register REG03 registration backend check_reg_03 "missing, blank, and 101-char X-Operator-Name are 400"
register REG04 registration backend check_reg_04 "exact max lengths of name, title, body, and operator are 201"
