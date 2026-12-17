# 画面（T7）。Playwright で一覧・登録・詳細・状態変更・エラー表示を確かめる。
# スイート ui だけでも DB と Backend が要るので dep は backend。
# Frontend がまだ起動していなければ、この中でビルドしてから起動する。

check_ui_01() {
  local id="$1"
  local log="${VERIFY_OUT}/playwright.log"
  local frontend="${VERIFY_ROOT}/frontend"
  : >"$log"

  if [[ ! -d "${frontend}/node_modules" ]]; then
    record "UI: npm ci"
    if ! (cd "$frontend" && npm ci >>"$log" 2>&1); then
      record_check "$id" fail "npm ci" "failed" "$log"
      return 1
    fi
  fi

  if [[ "${VERIFY_FRONTEND_LAUNCHED}" != true ]]; then
    record "UI: build frontend"
    if ! (cd "$frontend" && npm run build >>"$log" 2>&1); then
      record_check "$id" fail "npm run build" "failed" "$log"
      return 1
    fi
    if ! ensure_frontend_started; then
      record_check "$id" fail "frontend started" "failed" "${VERIFY_OUT}/frontend.log"
      return 1
    fi
  fi

  local sql="${VERIFY_OUT}/ui-reset.sql"
  cat >"$sql" <<'SQL'
TRUNCATE status_histories, applications RESTART IDENTITY;
ALTER SEQUENCE application_no_seq RESTART WITH 1;
SQL
  if ! db_query "$sql" "ui-reset" >/dev/null; then
    record_check "$id" fail "tables reset" "failed" "${VERIFY_OUT}/sql/ui-reset.err"
    return 1
  fi

  record "UI: playwright"
  if ! (
    cd "$frontend" &&
      export API_BASE_URL="http://127.0.0.1:${VERIFY_BACKEND_PORT}" &&
      export FRONTEND_BASE_URL="http://127.0.0.1:${VERIFY_FRONTEND_PORT}" &&
      export PGHOST=127.0.0.1 &&
      export PGPORT="${VERIFY_DB_PORT}" &&
      export PGUSER="${VERIFY_DB_USER}" &&
      export PGPASSWORD="${VERIFY_DB_PASSWORD}" &&
      export PGDATABASE="${VERIFY_DB_NAME}" &&
      npx playwright install chromium >>"$log" 2>&1 &&
      npx playwright test >>"$log" 2>&1
  ); then
    record_check "$id" fail "playwright test" "failed" "$log"
    return 1
  fi
  record_check "$id" pass "playwright test" "ok" "$log"
  return 0
}

register UI01 ui backend check_ui_01 "Playwright: list, register, detail, status changes, errors"
