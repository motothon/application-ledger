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

seed_timed_applications() {
  local tag="$1"
  local sql="${VERIFY_OUT}/seed-${tag}.sql"
  cat >"$sql" <<'SQL'
INSERT INTO applications
  (application_no, applicant_name, title, body, status, version, created_at, updated_at)
SELECT 'A-' || lpad(n::text, 6, '0'),
       '申請者',
       'title-' || n,
       'body',
       'RECEIVED',
       0,
       TIMESTAMPTZ '2026-01-01 00:00:00+00' + (n || ' seconds')::interval,
       TIMESTAMPTZ '2026-01-01 00:00:00+00' + (n || ' seconds')::interval
FROM generate_series(1, 21) AS n;
SQL
  db_query "$sql" "seed-${tag}" >/dev/null
}

get_applications() {
  local slug="$1"
  local query="$2"
  http GET "http://127.0.0.1:${VERIFY_BACKEND_PORT}/applications${query}" "" "" "${VERIFY_OUT}/http" "$slug"
}

check_lst_01() {
  local id="$1"
  local code body
  if ! reset_application_tables "$id"; then
    record_check "$id" fail "tables reset" "failed" "${VERIFY_OUT}/sql/reset-${id}.err"
    return 1
  fi
  code="$(get_applications lst01-empty "")"
  body="${VERIFY_OUT}/http/lst01-empty.body"
  if [[ "$code" != "200" ]]; then
    record_check "$id" fail "200 empty list" "$code" "$body"
    return 1
  fi
  if ! json_assert "$body" '
assert data["page"] == 0
assert data["size"] == 20
assert data["totalElements"] == 0
assert data["totalPages"] == 0
assert data["items"] == []
'; then
    record_check "$id" fail "default page=0 size=20 totals 0" "json mismatch" "$body"
    return 1
  fi
  if ! seed_timed_applications "$id"; then
    record_check "$id" fail "seed 21 rows" "failed" "${VERIFY_OUT}/sql/seed-${id}.err"
    return 1
  fi
  code="$(get_applications lst01-page0 "")"
  body="${VERIFY_OUT}/http/lst01-page0.body"
  if [[ "$code" != "200" ]]; then
    record_check "$id" fail "200 first page" "$code" "$body"
    return 1
  fi
  if ! json_assert "$body" '
assert data["page"] == 0 and data["size"] == 20
assert data["totalElements"] == 21 and data["totalPages"] == 2
assert len(data["items"]) == 20
assert data["items"][0]["title"] == "title-21"
assert "body" not in data["items"][0]
'; then
    record_check "$id" fail "page 0 size 20 of 21" "json mismatch" "$body"
    return 1
  fi
  code="$(get_applications lst01-page1 "?page=1&size=20")"
  body="${VERIFY_OUT}/http/lst01-page1.body"
  if ! json_assert "$body" '
assert data["page"] == 1 and data["size"] == 20
assert data["totalElements"] == 21 and data["totalPages"] == 2
assert len(data["items"]) == 1
assert data["items"][0]["title"] == "title-1"
'; then
    record_check "$id" fail "page 1 has the oldest row" "json mismatch" "$body"
    return 1
  fi
  record_check "$id" pass "default page/size and totals for 0 and 21 rows" "ok" "$body"
  return 0
}

check_lst_02() {
  local id="$1"
  local code body headers
  if ! reset_application_tables "$id"; then
    record_check "$id" fail "tables reset" "failed" "${VERIFY_OUT}/sql/reset-${id}.err"
    return 1
  fi
  local sql="${VERIFY_OUT}/seed-${id}-status.sql"
  cat >"$sql" <<'SQL'
INSERT INTO applications
  (application_no, applicant_name, title, body, status, version, created_at, updated_at)
VALUES
  ('A-000001', '申請者', 'received-1', '本文', 'RECEIVED', 0, TIMESTAMPTZ '2026-01-01 00:00:00+00', TIMESTAMPTZ '2026-01-01 00:00:00+00'),
  ('A-000002', '申請者', 'review', '本文', 'IN_REVIEW', 0, TIMESTAMPTZ '2026-01-02 00:00:00+00', TIMESTAMPTZ '2026-01-02 00:00:00+00'),
  ('A-000003', '申請者', 'received-2', '本文', 'RECEIVED', 0, TIMESTAMPTZ '2026-01-03 00:00:00+00', TIMESTAMPTZ '2026-01-03 00:00:00+00');
SQL
  if ! db_query "$sql" "seed-${id}-status" >/dev/null; then
    record_check "$id" fail "seed statuses" "failed" "${VERIFY_OUT}/sql/seed-${id}-status.err"
    return 1
  fi
  code="$(get_applications lst02-review "?status=IN_REVIEW")"
  body="${VERIFY_OUT}/http/lst02-review.body"
  if [[ "$code" != "200" ]]; then
    record_check "$id" fail "200 status filter" "$code" "$body"
    return 1
  fi
  if ! json_assert "$body" '
assert data["totalElements"] == 1
assert [i["title"] for i in data["items"]] == ["review"]
'; then
    record_check "$id" fail "IN_REVIEW filter" "json mismatch" "$body"
    return 1
  fi
  code="$(get_applications lst02-received "?status=RECEIVED")"
  body="${VERIFY_OUT}/http/lst02-received.body"
  if ! json_assert "$body" '
assert data["totalElements"] == 2
assert [i["title"] for i in data["items"]] == ["received-2", "received-1"]
'; then
    record_check "$id" fail "RECEIVED filter order" "json mismatch" "$body"
    return 1
  fi
  code="$(get_applications lst02-approved "?status=APPROVED")"
  body="${VERIFY_OUT}/http/lst02-approved.body"
  if ! json_assert "$body" '
assert data["totalElements"] == 0 and data["totalPages"] == 0 and data["items"] == []
'; then
    record_check "$id" fail "APPROVED filter empty" "json mismatch" "$body"
    return 1
  fi
  code="$(get_applications lst02-bad "?status=NOPE")"
  body="${VERIFY_OUT}/http/lst02-bad.body"
  headers="${VERIFY_OUT}/http/lst02-bad.headers"
  if [[ "$code" != "400" ]]; then
    record_check "$id" fail "400 invalid status" "$code" "$body"
    return 1
  fi
  if ! content_type_has "$headers" "application/problem+json"; then
    record_check "$id" fail "application/problem+json" "content-type mismatch" "$headers"
    return 1
  fi
  if ! json_assert "$body" '
assert "status" in [e["field"] for e in data["errors"]]
'; then
    record_check "$id" fail "errors include status" "json mismatch" "$body"
    return 1
  fi
  record_check "$id" pass "status filter and invalid status 400" "ok" "$body"
  return 0
}

check_lst_03() {
  local id="$1"
  local body
  if ! reset_application_tables "$id"; then
    record_check "$id" fail "tables reset" "failed" "${VERIFY_OUT}/sql/reset-${id}.err"
    return 1
  fi
  local sql="${VERIFY_OUT}/seed-${id}-sort.sql"
  cat >"$sql" <<'SQL'
INSERT INTO applications
  (application_no, applicant_name, title, body, status, version, created_at, updated_at)
VALUES
  ('A-000001', '申請者', 'older', '本文', 'RECEIVED', 0, TIMESTAMPTZ '2026-01-01 00:00:00+00', TIMESTAMPTZ '2026-01-01 00:00:00+00'),
  ('A-000002', '申請者', 'tie-low', '本文', 'RECEIVED', 0, TIMESTAMPTZ '2026-03-01 00:00:00+00', TIMESTAMPTZ '2026-03-01 00:00:00+00'),
  ('A-000003', '申請者', 'tie-high', '本文', 'RECEIVED', 0, TIMESTAMPTZ '2026-03-01 00:00:00+00', TIMESTAMPTZ '2026-03-01 00:00:00+00');
SQL
  if ! db_query "$sql" "seed-${id}-sort" >/dev/null; then
    record_check "$id" fail "seed sort rows" "failed" "${VERIFY_OUT}/sql/seed-${id}-sort.err"
    return 1
  fi
  get_applications lst03 "" >/dev/null
  body="${VERIFY_OUT}/http/lst03.body"
  if ! json_assert "$body" '
assert [i["title"] for i in data["items"]] == ["tie-high", "tie-low", "older"]
'; then
    record_check "$id" fail "created_at desc then id desc" "json mismatch" "$body"
    return 1
  fi
  record_check "$id" pass "newest first, same timestamp breaks ties by id desc" "ok" "$body"
  return 0
}

check_lst_04() {
  local id="$1"
  local code body headers query field
  if ! reset_application_tables "$id"; then
    record_check "$id" fail "tables reset" "failed" "${VERIFY_OUT}/sql/reset-${id}.err"
    return 1
  fi
  local -a bad_queries=("size=0|size" "size=101|size" "page=-1|page")
  for spec in "${bad_queries[@]}"; do
    query="${spec%%|*}"
    field="${spec##*|}"
    code="$(get_applications "lst04-${field}-${query}" "?${query}")"
    body="${VERIFY_OUT}/http/lst04-${field}-${query}.body"
    headers="${VERIFY_OUT}/http/lst04-${field}-${query}.headers"
    if [[ "$code" != "400" ]]; then
      record_check "$id" fail "400 ${query}" "$code" "$body"
      return 1
    fi
    if ! content_type_has "$headers" "application/problem+json"; then
      record_check "$id" fail "application/problem+json for ${query}" "content-type mismatch" "$headers"
      return 1
    fi
    if ! json_assert "$body" "assert \"${field}\" in [e['field'] for e in data['errors']]"; then
      record_check "$id" fail "errors include ${field}" "json mismatch" "$body"
      return 1
    fi
  done
  for size in 1 100; do
    code="$(get_applications "lst04-size-${size}" "?page=0&size=${size}")"
    body="${VERIFY_OUT}/http/lst04-size-${size}.body"
    if [[ "$code" != "200" ]]; then
      record_check "$id" fail "200 size=${size}" "$code" "$body"
      return 1
    fi
    if ! json_assert "$body" "assert data['page'] == 0 and data['size'] == ${size}"; then
      record_check "$id" fail "echo size=${size}" "json mismatch" "$body"
      return 1
    fi
  done
  record_check "$id" pass "size 0/101 and page -1 are 400; size 1/100 are 200" "ok" "$body"
  return 0
}

register LST01 list backend check_lst_01 "default page 0 size 20 and totals"
register LST02 list backend check_lst_02 "filter by status; invalid status is 400"
register LST03 list backend check_lst_03 "sort by created_at desc, then id desc"
register LST04 list backend check_lst_04 "size 0/101 and page -1 are 400; size 1/100 are 200"
