# 画面（T7）。Playwright で一覧・登録・詳細・状態変更・エラー表示を確かめる。
# スイート ui だけでも DB と Backend が要るので dep は backend。
# Frontend がまだ起動していなければ、この中でビルドしてから起動する。

_ui_ensure_frontend() {
  local log="$1"
  local frontend="${VERIFY_ROOT}/frontend"
  if [[ ! -d "${frontend}/node_modules" ]]; then
    record "UI: npm ci"
    if ! (cd "$frontend" && npm ci >>"$log" 2>&1); then
      return 1
    fi
  fi
  if [[ "${VERIFY_FRONTEND_LAUNCHED}" != true ]]; then
    record "UI: build frontend"
    if ! (cd "$frontend" && npm run build >>"$log" 2>&1); then
      return 1
    fi
    if ! ensure_frontend_started; then
      return 1
    fi
  fi
  return 0
}

_ui_playwright_global_setup() {
  local log="$1"
  local frontend="${VERIFY_ROOT}/frontend"
  (
    cd "$frontend" &&
      export FRONTEND_BASE_URL="http://localhost:${VERIFY_FRONTEND_PORT}" &&
      export E2E_RESET_DB="${E2E_RESET_DB:-}" &&
      export PGHOST=127.0.0.1 &&
      export PGPORT="${VERIFY_DB_PORT}" &&
      export PGUSER="${VERIFY_DB_USER}" &&
      export PGPASSWORD="${VERIFY_DB_PASSWORD}" &&
      export PGDATABASE="${VERIFY_DB_NAME}" &&
      npx playwright install chromium >>"$log" 2>&1 &&
      npx playwright test e2e/01-register.spec.ts --project=applicant --grep '^$' >>"$log" 2>&1 || true
  )
  if [[ ! -f "${frontend}/e2e/.auth/applicant1.json" ]]; then
    return 1
  fi
  return 0
}

_ui_logged_in_h1() {
  local frontend="${VERIFY_ROOT}/frontend"
  local port="${VERIFY_FRONTEND_PORT}"
  python3 - "$frontend" "$port" <<'PY'
import json
import re
import sys
import urllib.request
from pathlib import Path

frontend, port = sys.argv[1], sys.argv[2]
state_path = Path(frontend) / "e2e" / ".auth" / "applicant1.json"
if not state_path.is_file():
    sys.exit(2)
state = json.loads(state_path.read_text())
cookies = "; ".join(
    f"{c['name']}={c['value']}"
    for c in state.get("cookies", [])
    if c.get("name")
)
req = urllib.request.Request(
    f"http://127.0.0.1:{port}/",
    headers={"Cookie": cookies},
)
body = urllib.request.urlopen(req, timeout=15).read().decode("utf-8", "replace")
match = re.search(r"<h1[^>]*>([^<]*)</h1>", body)
print(match.group(1) if match else "")
PY
}

check_ui_02() {
  local id="$1"
  local log="${VERIFY_OUT}/ui-heading.log"
  : >"$log"

  if ! _ui_ensure_frontend "$log"; then
    record_check "$id" fail "frontend ready" "failed" "$log"
    return 1
  fi
  if ! ensure_verify_keycloak "$log"; then
    record_check "$id" fail "keycloak" "failed" "$log"
    return 1
  fi

  unset E2E_RESET_DB
  if ! _ui_playwright_global_setup "$log"; then
    record_check "$id" fail "playwright global setup" "failed" "$log"
    return 1
  fi

  local expected actual
  expected="$(policy_heading)"
  if ! actual="$(_ui_logged_in_h1 2>>"$log")"; then
    record_check "$id" fail "logged-in h1" "no applicant storage" "$log"
    return 1
  fi
  if [[ "$actual" == "$expected" ]]; then
    record_check "$id" pass "logged-in h1" "$actual" "$log"
    return 0
  fi
  record_check "$id" fail "logged-in h1" "got '${actual}' want '${expected}'" "$log"
  return 1
}

check_ui_01() {
  local id="$1"
  local log="${VERIFY_OUT}/playwright.log"
  local frontend="${VERIFY_ROOT}/frontend"
  : >"$log"

  if ! _ui_ensure_frontend "$log"; then
    record_check "$id" fail "frontend ready" "failed" "$log"
    return 1
  fi

  # 先行の API チェックで行が入っている。空にするのは Playwright の global-setup が一箇所。
  # E2E_RESET_DB=1 を明示したときだけ。PG* はスキルが起動した DB を指す。
  if ! ensure_verify_keycloak "$log"; then
    record_check "$id" fail "keycloak" "failed" "$log"
    return 1
  fi

  record "UI: playwright"
  if ! (
    cd "$frontend" &&
      export FRONTEND_BASE_URL="http://localhost:${VERIFY_FRONTEND_PORT}" &&
      export E2E_RESET_DB=1 &&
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

register UI02 ui backend check_ui_02 "logged-in home h1 matches policy heading"
register UI01 ui backend check_ui_01 "Playwright: list, register, detail, status changes, errors"