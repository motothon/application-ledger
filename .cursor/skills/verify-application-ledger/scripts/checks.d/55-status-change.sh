# 状態変更 API（T6）。関数名は 52〜54 とぶつからないようにする。

st_snapshot() {
  local app_id="$1"
  local tag="$2"
  local sql="${VERIFY_OUT}/st-snap-${tag}.sql"
  cat >"$sql" <<SQL
SELECT a.status || '|' || a.version::text || '|' || a.applicant_name || '|' || a.title || '|' || a.body || '|' ||
       (SELECT count(*)::text FROM status_histories h WHERE h.application_id = a.id)
FROM applications a
WHERE a.id = ${app_id};
SQL
  local out
  out="$(db_query "$sql" "st-snap-${tag}")" || return 1
  python3 - "$out" <<'PY'
import sys
text = open(sys.argv[1], encoding="utf-8").read()
for line in text.splitlines():
    line = line.strip()
    if "|" in line and not line.startswith("-"):
        print(line)
        raise SystemExit(0)
raise SystemExit(1)
PY
}

st_change() {
  local slug="$1"
  local app_id="$2"
  local operator="$3"
  local json="$4"
  local headers="${VERIFY_OUT}/${slug}.req.headers"
  local body="${VERIFY_OUT}/${slug}.req.json"
  if [[ -n "$operator" ]]; then
    printf 'Content-Type: application/json\nX-Operator-Name: %s\n' "$operator" >"$headers"
  else
    printf 'Content-Type: application/json\n' >"$headers"
  fi
  printf '%s' "$json" >"$body"
  http POST "http://127.0.0.1:${VERIFY_BACKEND_PORT}/applications/${app_id}/status-changes" \
    "$headers" "$body" "${VERIFY_OUT}/http" "$slug"
}

st_app_id() {
  python3 -c 'import json,sys; print(json.load(open(sys.argv[1], encoding="utf-8"))["id"])' "$1"
}

check_stc_01() {
  local id="$1"
  local code body headers app_id before after
  if ! reset_application_tables "$id"; then
    record_check "$id" fail "tables reset" "failed" "${VERIFY_OUT}/sql/reset-${id}.err"
    return 1
  fi
  code="$(post_application stc01-create "registrar" '{"applicantName":"山田 太郎","title":"出張申請","body":"本文です"}')"
  body="${VERIFY_OUT}/http/stc01-create.body"
  if [[ "$code" != "201" ]]; then
    record_check "$id" fail "201 create" "$code" "$body"
    return 1
  fi
  app_id="$(st_app_id "$body")"
  sleep 1
  code="$(st_change stc01 "$app_id" "reviewer" '{"toStatus":"IN_REVIEW","version":0,"reason":"無視"}')"
  body="${VERIFY_OUT}/http/stc01.body"
  headers="${VERIFY_OUT}/http/stc01.headers"
  if [[ "$code" != "200" ]]; then
    record_check "$id" fail "200" "$code" "$body"
    return 1
  fi
  if ! content_type_has "$headers" "application/json"; then
    record_check "$id" fail "application/json" "content-type mismatch" "$headers"
    return 1
  fi
  if ! json_assert "$body" '
assert data["status"] == "IN_REVIEW"
assert data["version"] == 1
assert data["applicantName"] == "山田 太郎"
assert data["title"] == "出張申請"
assert data["body"] == "本文です"
assert data["createdAt"] != data["updatedAt"]
assert len(data["history"]) == 2
h = data["history"][1]
assert h["fromStatus"] == "RECEIVED"
assert h["toStatus"] == "IN_REVIEW"
assert h["changedBy"] == "reviewer"
assert h["reason"] is None
assert h["changedAt"]
'; then
    record_check "$id" fail "review started, version +1, history" "json mismatch" "$body"
    return 1
  fi
  if ! after="$(st_snapshot "$app_id" stc01)"; then
    record_check "$id" fail "db snapshot" "query failed" "${VERIFY_OUT}/sql/st-snap-stc01.err"
    return 1
  fi
  if [[ "$after" != "IN_REVIEW|1|山田 太郎|出張申請|本文です|2" ]]; then
    record_check "$id" fail "IN_REVIEW|1|...|2" "$after" "${VERIFY_OUT}/sql/st-snap-stc01.combined"
    return 1
  fi
  record_check "$id" pass "RECEIVED to IN_REVIEW updates status, version, history" "ok" "$body"
  return 0
}

check_stc_02() {
  local id="$1"
  local code body app_id before after
  if ! reset_application_tables "$id"; then
    record_check "$id" fail "tables reset" "failed" "${VERIFY_OUT}/sql/reset-${id}.err"
    return 1
  fi
  code="$(post_application stc02-create "registrar" '{"applicantName":"山田 太郎","title":"出張申請","body":"本文です"}')"
  body="${VERIFY_OUT}/http/stc02-create.body"
  if [[ "$code" != "201" ]]; then
    record_check "$id" fail "201 create" "$code" "$body"
    return 1
  fi
  app_id="$(st_app_id "$body")"
  before="$(st_snapshot "$app_id" stc02-before)" || {
    record_check "$id" fail "snapshot" "query failed" "${VERIFY_OUT}/sql/st-snap-stc02-before.err"
    return 1
  }
  code="$(st_change stc02-approve "$app_id" "reviewer" '{"toStatus":"APPROVED","version":0,"reason":"不足ではない"}')"
  body="${VERIFY_OUT}/http/stc02-approve.body"
  headers="${VERIFY_OUT}/http/stc02-approve.headers"
  if [[ "$code" != "409" ]]; then
    record_check "$id" fail "409 disallowed" "$code" "$body"
    return 1
  fi
  if ! content_type_has "$headers" "application/problem+json"; then
    record_check "$id" fail "application/problem+json" "content-type mismatch" "$headers"
    return 1
  fi
  if ! json_assert "$body" '
assert data["status"] == 409
assert "errors" not in data
assert "状態変更はできません" in data["detail"]
'; then
    record_check "$id" fail "ProblemDetail without errors" "json mismatch" "$body"
    return 1
  fi
  code="$(st_change stc02-return "$app_id" "reviewer" '{"toStatus":"RETURNED","version":0,"reason":"受付から差戻しは不可"}')"
  if [[ "$code" != "409" ]]; then
    record_check "$id" fail "409 received to returned" "$code" "${VERIFY_OUT}/http/stc02-return.body"
    return 1
  fi
  code="$(st_change stc02-same "$app_id" "reviewer" '{"toStatus":"RECEIVED","version":0}')"
  if [[ "$code" != "409" ]]; then
    record_check "$id" fail "409 same status" "$code" "${VERIFY_OUT}/http/stc02-same.body"
    return 1
  fi
  after="$(st_snapshot "$app_id" stc02-after)" || {
    record_check "$id" fail "snapshot after" "query failed" "${VERIFY_OUT}/sql/st-snap-stc02-after.err"
    return 1
  }
  if [[ "$before" != "$after" ]]; then
    record_check "$id" fail "db unchanged" "before=$before after=$after" "${VERIFY_OUT}/sql/st-snap-stc02-after.combined"
    return 1
  fi
  record_check "$id" pass "disallowed transitions are 409 and leave rows unchanged" "ok" "$body"
  return 0
}

check_stc_03() {
  local id="$1"
  local code body app_id
  if ! reset_application_tables "$id"; then
    record_check "$id" fail "tables reset" "failed" "${VERIFY_OUT}/sql/reset-${id}.err"
    return 1
  fi
  code="$(post_application stc03-create "registrar" '{"applicantName":"山田 太郎","title":"出張申請","body":"本文です"}')"
  body="${VERIFY_OUT}/http/stc03-create.body"
  if [[ "$code" != "201" ]]; then
    record_check "$id" fail "201 create" "$code" "$body"
    return 1
  fi
  app_id="$(st_app_id "$body")"
  code="$(st_change stc03-review "$app_id" "reviewer" '{"toStatus":"IN_REVIEW","version":0}')"
  if [[ "$code" != "200" ]]; then
    record_check "$id" fail "200 review" "$code" "${VERIFY_OUT}/http/stc03-review.body"
    return 1
  fi
  code="$(st_change stc03-return "$app_id" "returner" '{"toStatus":"RETURNED","version":1,"reason":"差戻し理由"}')"
  body="${VERIFY_OUT}/http/stc03-return.body"
  if [[ "$code" != "200" ]]; then
    record_check "$id" fail "200 returned" "$code" "$body"
    return 1
  fi
  if ! json_assert "$body" '
assert data["status"] == "RETURNED"
assert data["version"] == 2
h = [x for x in data["history"] if x["toStatus"] == "RETURNED"]
assert len(h) == 1
assert h[0]["fromStatus"] == "IN_REVIEW"
assert h[0]["reason"] == "差戻し理由"
assert h[0]["changedBy"] == "returner"
'; then
    record_check "$id" fail "return reason stored" "json mismatch" "$body"
    return 1
  fi
  code="$(st_change stc03-resubmit "$app_id" "resubmitter" '{"toStatus":"RECEIVED","version":2,"reason":"メモ"}')"
  body="${VERIFY_OUT}/http/stc03-resubmit.body"
  if [[ "$code" != "200" ]]; then
    record_check "$id" fail "200 resubmit" "$code" "$body"
    return 1
  fi
  if ! json_assert "$body" '
assert data["status"] == "RECEIVED"
assert data["version"] == 3
assert data["applicantName"] == "山田 太郎"
assert data["title"] == "出張申請"
assert data["body"] == "本文です"
assert len(data["history"]) == 4
last = [x for x in data["history"] if x["fromStatus"] == "RETURNED"][0]
assert last["toStatus"] == "RECEIVED"
assert last["reason"] is None
assert last["changedBy"] == "resubmitter"
kept = [x for x in data["history"] if x["toStatus"] == "RETURNED"][0]
assert kept["reason"] == "差戻し理由"
'; then
    record_check "$id" fail "resubmit keeps content" "json mismatch" "$body"
    return 1
  fi
  local snap
  snap="$(st_snapshot "$app_id" stc03)" || {
    record_check "$id" fail "db snapshot" "query failed" "${VERIFY_OUT}/sql/st-snap-stc03.err"
    return 1
  }
  if [[ "$snap" != "RECEIVED|3|山田 太郎|出張申請|本文です|4" ]]; then
    record_check "$id" fail "content unchanged in db" "$snap" "${VERIFY_OUT}/sql/st-snap-stc03.combined"
    return 1
  fi
  record_check "$id" pass "return stores reason; resubmit restores RECEIVED without editing content" "ok" "$body"
  return 0
}

check_stc_04() {
  local id="$1"
  local code body headers app_id before after
  if ! reset_application_tables "$id"; then
    record_check "$id" fail "tables reset" "failed" "${VERIFY_OUT}/sql/reset-${id}.err"
    return 1
  fi
  code="$(post_application stc04-create "registrar" '{"applicantName":"山田 太郎","title":"出張申請","body":"本文です"}')"
  body="${VERIFY_OUT}/http/stc04-create.body"
  if [[ "$code" != "201" ]]; then
    record_check "$id" fail "201 create" "$code" "$body"
    return 1
  fi
  app_id="$(st_app_id "$body")"
  code="$(st_change stc04-review "$app_id" "reviewer" '{"toStatus":"IN_REVIEW","version":0}')"
  if [[ "$code" != "200" ]]; then
    record_check "$id" fail "200 review" "$code" "${VERIFY_OUT}/http/stc04-review.body"
    return 1
  fi
  before="$(st_snapshot "$app_id" stc04-before)" || {
    record_check "$id" fail "snapshot" "query failed" "${VERIFY_OUT}/sql/st-snap-stc04-before.err"
    return 1
  }
  code="$(st_change stc04-noreason "$app_id" "reviewer" '{"toStatus":"RETURNED","version":1}')"
  body="${VERIFY_OUT}/http/stc04-noreason.body"
  headers="${VERIFY_OUT}/http/stc04-noreason.headers"
  if [[ "$code" != "400" ]]; then
    record_check "$id" fail "400 missing reason" "$code" "$body"
    return 1
  fi
  if ! content_type_has "$headers" "application/problem+json"; then
    record_check "$id" fail "application/problem+json" "content-type mismatch" "$headers"
    return 1
  fi
  if ! json_assert "$body" '
fields = [e["field"] for e in data["errors"]]
assert "reason" in fields
assert all(e.get("message") for e in data["errors"])
'; then
    record_check "$id" fail "errors include reason" "json mismatch" "$body"
    return 1
  fi
  code="$(st_change stc04-noheader "$app_id" "" '{"toStatus":"APPROVED","version":1}')"
  body="${VERIFY_OUT}/http/stc04-noheader.body"
  if [[ "$code" != "400" ]]; then
    record_check "$id" fail "400 missing operator" "$code" "$body"
    return 1
  fi
  if ! json_assert "$body" '
fields = [e["field"] for e in data["errors"]]
assert "X-Operator-Name" in fields
'; then
    record_check "$id" fail "errors include operator" "json mismatch" "$body"
    return 1
  fi
  code="$(st_change stc04-missing 999999 "reviewer" '{"toStatus":"APPROVED","version":1}')"
  body="${VERIFY_OUT}/http/stc04-missing.body"
  headers="${VERIFY_OUT}/http/stc04-missing.headers"
  if [[ "$code" != "404" ]]; then
    record_check "$id" fail "404" "$code" "$body"
    return 1
  fi
  if ! content_type_has "$headers" "application/problem+json"; then
    record_check "$id" fail "404 problem+json" "content-type mismatch" "$headers"
    return 1
  fi
  after="$(st_snapshot "$app_id" stc04-after)" || {
    record_check "$id" fail "snapshot after" "query failed" "${VERIFY_OUT}/sql/st-snap-stc04-after.err"
    return 1
  }
  if [[ "$before" != "$after" ]]; then
    record_check "$id" fail "db unchanged after 400 and 404" "before=$before after=$after" "${VERIFY_OUT}/sql/st-snap-stc04-after.combined"
    return 1
  fi
  record_check "$id" pass "missing reason and operator are 400; unknown id is 404; rows stay" "ok" "$body"
  return 0
}

register STC01 status-change backend check_stc_01 "POST status-changes starts review and appends history"
register STC02 status-change backend check_stc_02 "disallowed transitions return 409 and do not write"
register STC03 status-change backend check_stc_03 "return keeps reason; resubmit does not edit the application"
register STC04 status-change backend check_stc_04 "bad input is 400 and unknown id is 404 without writes"
