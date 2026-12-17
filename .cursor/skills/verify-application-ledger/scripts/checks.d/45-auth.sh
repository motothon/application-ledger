# 認証つき API の呼び出しの部品（T11）。開発用 Keycloak（ダミー値。本番で使わない）のテストユーザーでログインし、
# アクセストークンを Authorization に付ける。トークンは証拠のディレクトリへ書かない。
# 要求ヘッダーのファイルは一時ディレクトリに置き、最後に消す（AUTH99）。

verify_secret_dir() {
  local dir
  dir="${TMPDIR:-/tmp}/verify-al-secrets-$(id -u)-${VERIFY_BACKEND_PORT:-0}"
  mkdir -p "$dir"
  chmod 700 "$dir"
  echo "$dir"
}

# 使い方: auth_request_headers <slug> <applicant1|approver1|norole1|"">
# 空のユーザーはトークンなし。ヘッダーのファイルのパスを出す。
auth_request_headers() {
  local slug="$1" user="$2" file token
  file="$(verify_secret_dir)/${slug}.req.headers"
  printf 'Content-Type: application/json\n' >"$file"
  if [[ -n "$user" ]]; then
    if ! keycloak_issuer_ready; then
      ensure_verify_keycloak "${VERIFY_OUT}/keycloak.log" || return 1
    fi
    token="$(python3 "${VERIFY_SKILL}/scripts/lib/keycloak-token.py" "$user" 2>>"${VERIFY_OUT}/verify.log")" || return 1
    printf 'Authorization: Bearer %s\n' "$token" >>"$file"
  fi
  echo "$file"
}

# 使い方: auth_get <slug> <path> <user>
auth_get() {
  local slug="$1" path="$2" user="$3" headers
  headers="$(auth_request_headers "$slug" "$user")" || return 1
  http GET "http://127.0.0.1:${VERIFY_BACKEND_PORT}${path}" "$headers" "" "${VERIFY_OUT}/http" "$slug"
}

check_auth_01() {
  local id="$1" code body headers
  if ! reset_application_tables "$id"; then
    record_check "$id" fail "tables reset" "failed" "${VERIFY_OUT}/sql/reset-${id}.err"
    return 1
  fi
  code="$(auth_get auth01-none /applications "")"
  body="${VERIFY_OUT}/http/auth01-none.body"
  headers="${VERIFY_OUT}/http/auth01-none.headers"
  if [[ "$code" != "401" ]]; then
    record_check "$id" fail "401 without token" "$code" "$body"
    return 1
  fi
  if ! grep -qi '^www-authenticate: *Bearer' "$headers"; then
    record_check "$id" fail "WWW-Authenticate: Bearer" "header mismatch" "$headers"
    return 1
  fi
  if ! content_type_has "$headers" "application/problem+json"; then
    record_check "$id" fail "application/problem+json" "content-type mismatch" "$headers"
    return 1
  fi
  code="$(post_application auth01-post-none "" '{"applicantName":"申請者","title":"題","body":"本文"}')"
  if [[ "$code" != "401" ]]; then
    record_check "$id" fail "401 POST without token" "$code" "${VERIFY_OUT}/http/auth01-post-none.body"
    return 1
  fi
  local token tampered_headers
  tampered_headers="$(verify_secret_dir)/auth01-tampered.req.headers"
  token="$(python3 "${VERIFY_SKILL}/scripts/lib/keycloak-token.py" applicant1 2>>"${VERIFY_OUT}/verify.log")" || {
    record_check "$id" fail "token for applicant1" "login failed" "${VERIFY_OUT}/verify.log"
    return 1
  }
  printf 'Authorization: Bearer %sAAAA\n' "$token" >"$tampered_headers"
  code="$(http GET "http://127.0.0.1:${VERIFY_BACKEND_PORT}/applications" "$tampered_headers" "" "${VERIFY_OUT}/http" auth01-tampered)"
  if [[ "$code" != "401" ]]; then
    record_check "$id" fail "401 tampered token" "$code" "${VERIFY_OUT}/http/auth01-tampered.body"
    return 1
  fi
  if grep -q "$token" "${VERIFY_OUT}/http/auth01-none.body" "${VERIFY_OUT}/http/auth01-tampered.body" 2>/dev/null; then
    record_check "$id" fail "no token in response body" "token found" "${VERIFY_OUT}/http/auth01-tampered.body"
    return 1
  fi
  record_check "$id" pass "no token and tampered token are 401 ProblemDetail with WWW-Authenticate: Bearer" "ok" "$headers"
  return 0
}

check_auth_02() {
  local id="$1" code body headers
  if ! reset_application_tables "$id"; then
    record_check "$id" fail "tables reset" "failed" "${VERIFY_OUT}/sql/reset-${id}.err"
    return 1
  fi
  code="$(post_application auth02-create "applicant1" '{"applicantName":"申請者","title":"題","body":"本文"}')"
  body="${VERIFY_OUT}/http/auth02-create.body"
  if [[ "$code" != "201" ]]; then
    record_check "$id" fail "201 applicant1 registers" "$code" "$body"
    return 1
  fi
  local app_id
  app_id="$(st_app_id "$body")"
  local want got
  # ユーザー、メソッド、パス、本文、期待する状態コード
  local -a cases=(
    "norole1|GET|/applications||403"
    "norole1|GET|/applications/${app_id}||403"
    "approver1|GET|/applications||200"
    "applicant1|GET|/applications/${app_id}||200"
    "approver1|POST|/applications|{\"applicantName\":\"a\",\"title\":\"t\",\"body\":\"b\"}|403"
    "norole1|POST|/applications|{\"applicantName\":\"a\",\"title\":\"t\",\"body\":\"b\"}|403"
    "applicant1|POST|/applications/${app_id}/status-changes|{\"toStatus\":\"IN_REVIEW\",\"version\":0}|403"
    "applicant1|POST|/applications/${app_id}/status-changes|{\"toStatus\":\"APPROVED\",\"version\":0}|403"
    "applicant1|POST|/applications/${app_id}/status-changes|{\"toStatus\":\"RETURNED\",\"version\":0,\"reason\":\"x\"}|403"
    "norole1|POST|/applications/${app_id}/status-changes|{\"toStatus\":\"IN_REVIEW\",\"version\":0}|403"
    "applicant1|POST|/applications/999999/status-changes|{\"toStatus\":\"IN_REVIEW\",\"version\":0}|403"
    "approver1|POST|/applications/999999/status-changes|{\"toStatus\":\"IN_REVIEW\",\"version\":0}|404"
  )
  local n=0 entry user method path json
  for entry in "${cases[@]}"; do
    n=$((n + 1))
    IFS='|' read -r user method path json want <<<"$entry"
    local slug="auth02-${n}"
    if [[ "$method" == "GET" ]]; then
      got="$(auth_get "$slug" "$path" "$user")"
    else
      headers="$(auth_request_headers "$slug" "$user")" || {
        record_check "$id" fail "token for ${user}" "login failed" "${VERIFY_OUT}/verify.log"
        return 1
      }
      printf '%s' "$json" >"${VERIFY_OUT}/${slug}.req.json"
      got="$(http POST "http://127.0.0.1:${VERIFY_BACKEND_PORT}${path}" "$headers" "${VERIFY_OUT}/${slug}.req.json" "${VERIFY_OUT}/http" "$slug")"
    fi
    if [[ "$got" != "$want" ]]; then
      record_check "$id" fail "${user} ${method} ${path} -> ${want}" "$got" "${VERIFY_OUT}/http/${slug}.body"
      return 1
    fi
    if [[ "$want" == "403" ]]; then
      if ! content_type_has "${VERIFY_OUT}/http/${slug}.headers" "application/problem+json"; then
        record_check "$id" fail "403 is problem+json" "content-type mismatch" "${VERIFY_OUT}/http/${slug}.headers"
        return 1
      fi
    fi
  done
  if [[ "$(table_count applications auth02-after)" != "1" ]]; then
    record_check "$id" fail "only the first registration was stored" "count mismatch" "${VERIFY_OUT}/sql/count-auth02-after.out"
    return 1
  fi
  record_check "$id" pass "role matrix on real Keycloak tokens: 403 for missing roles, 404 only after the role check" "ok" "${VERIFY_OUT}/http"
  return 0
}

check_auth_99() {
  local id="$1" dir
  dir="${TMPDIR:-/tmp}/verify-al-secrets-$(id -u)-${VERIFY_BACKEND_PORT:-0}"
  rm -rf "$dir"
  if [[ -e "$dir" ]]; then
    record_check "$id" fail "secret header directory removed" "still exists" "$dir"
    return 1
  fi
  record_check "$id" pass "secret header directory removed" "ok" "$dir"
  return 0
}

register AUTH01 auth backend check_auth_01 "no token and tampered token are 401 ProblemDetail with WWW-Authenticate: Bearer"
register AUTH02 auth backend check_auth_02 "role matrix with real Keycloak tokens (403 before 404)"
register_after_teardown AUTH99 auth check_auth_99 "temporary request header files removed"
