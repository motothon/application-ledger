# 楽観ロック（T6）。古い version を順に送る。同時に届いた2リクエストは JUnit で確かめる。

cnc_snapshot() {
  local app_id="$1"
  local tag="$2"
  local sql="${VERIFY_OUT}/cnc-snap-${tag}.sql"
  cat >"$sql" <<SQL
SELECT a.status || '|' || a.version::text || '|' ||
       (SELECT count(*)::text FROM status_histories h WHERE h.application_id = a.id)
FROM applications a
WHERE a.id = ${app_id};
SQL
  local out
  out="$(db_query "$sql" "cnc-snap-${tag}")" || return 1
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

cnc_change() {
  local slug="$1"
  local app_id="$2"
  local json="$3"
  local headers="${VERIFY_OUT}/${slug}.req.headers"
  local body="${VERIFY_OUT}/${slug}.req.json"
  printf 'Content-Type: application/json\nX-Operator-Name: reviewer\n' >"$headers"
  printf '%s' "$json" >"$body"
  http POST "http://127.0.0.1:${VERIFY_BACKEND_PORT}/applications/${app_id}/status-changes" \
    "$headers" "$body" "${VERIFY_OUT}/http" "$slug"
}

check_cnc_01() {
  local id="$1"
  local code body headers app_id before after
  if ! reset_application_tables "$id"; then
    record_check "$id" fail "tables reset" "failed" "${VERIFY_OUT}/sql/reset-${id}.err"
    return 1
  fi
  code="$(post_application cnc01-create "registrar" '{"applicantName":"山田 太郎","title":"出張申請","body":"本文です"}')"
  body="${VERIFY_OUT}/http/cnc01-create.body"
  if [[ "$code" != "201" ]]; then
    record_check "$id" fail "201 create" "$code" "$body"
    return 1
  fi
  app_id="$(python3 -c 'import json,sys; print(json.load(open(sys.argv[1], encoding="utf-8"))["id"])' "$body")"
  code="$(cnc_change cnc01-review "$app_id" '{"toStatus":"IN_REVIEW","version":0}')"
  if [[ "$code" != "200" ]]; then
    record_check "$id" fail "200 review" "$code" "${VERIFY_OUT}/http/cnc01-review.body"
    return 1
  fi
  before="$(cnc_snapshot "$app_id" cnc01-before)" || {
    record_check "$id" fail "snapshot" "query failed" "${VERIFY_OUT}/sql/cnc-snap-cnc01-before.err"
    return 1
  }
  if [[ "$before" != "IN_REVIEW|1|2" ]]; then
    record_check "$id" fail "IN_REVIEW|1|2" "$before" "${VERIFY_OUT}/sql/cnc-snap-cnc01-before.combined"
    return 1
  fi
  code="$(cnc_change cnc01-stale "$app_id" '{"toStatus":"APPROVED","version":0}')"
  body="${VERIFY_OUT}/http/cnc01-stale.body"
  headers="${VERIFY_OUT}/http/cnc01-stale.headers"
  if [[ "$code" != "409" ]]; then
    record_check "$id" fail "409 stale version" "$code" "$body"
    return 1
  fi
  if ! content_type_has "$headers" "application/problem+json"; then
    record_check "$id" fail "application/problem+json" "content-type mismatch" "$headers"
    return 1
  fi
  if ! json_assert "$body" '
assert data["status"] == 409
assert "errors" not in data
assert "重な" in data["detail"]
'; then
    record_check "$id" fail "version conflict ProblemDetail" "json mismatch" "$body"
    return 1
  fi
  after="$(cnc_snapshot "$app_id" cnc01-after)" || {
    record_check "$id" fail "snapshot after" "query failed" "${VERIFY_OUT}/sql/cnc-snap-cnc01-after.err"
    return 1
  }
  if [[ "$before" != "$after" ]]; then
    record_check "$id" fail "db unchanged" "before=$before after=$after" "${VERIFY_OUT}/sql/cnc-snap-cnc01-after.combined"
    return 1
  fi
  record_check "$id" pass "stale version on an allowed transition is 409 and adds no history" "ok" "$body"
  return 0
}

register CNC01 concurrency backend check_cnc_01 "old version returns 409 and leaves status and history unchanged"
