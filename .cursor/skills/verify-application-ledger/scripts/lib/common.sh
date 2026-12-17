# shellcheck shell=bash
# Shared helpers for verify-application-ledger. Source after VERIFY_* env is set.

set -euo pipefail

VERIFY_CHECKS_FILE="${VERIFY_CHECKS_FILE:-}"

if [[ -z "${VERIFY_POLICY_FILE:-}" ]]; then
  VERIFY_POLICY_FILE="${VERIFY_SKILL:?}/policy.json"
fi

_policy_json() {
  python3 - "$VERIFY_POLICY_FILE" "$1" <<'PY'
import json, sys
path, key = sys.argv[1], sys.argv[2]
with open(path) as f:
    data = json.load(f)
keys = key.split(".")
v = data
for k in keys:
    v = v[k]
if isinstance(v, (dict, list)):
    print(json.dumps(v))
else:
    print(v)
PY
}

policy_heading() { _policy_json heading; }
policy_port_min() { _policy_json portRange.min; }
policy_port_max() { _policy_json portRange.max; }

port_forbidden() {
  local port="$1"
  python3 - "$VERIFY_POLICY_FILE" "$port" <<'PY'
import json, sys
path, port = sys.argv[1], int(sys.argv[2])
with open(path) as f:
    data = json.load(f)
if port in data.get("forbiddenPorts", []):
    sys.exit(0)
sys.exit(1)
PY
}

port_in_range() {
  local port="$1"
  local min max
  min="$(policy_port_min)"
  max="$(policy_port_max)"
  [[ "$port" -ge "$min" && "$port" -le "$max" ]]
}

port_listening() {
  local port="$1"
  if command -v ss >/dev/null 2>&1; then
    ss -ltn 2>/dev/null | grep -qE ":${port}[[:space:]]"
    return
  fi
  if command -v lsof >/dev/null 2>&1; then
    lsof -nP -iTCP:"$port" -sTCP:LISTEN -t >/dev/null 2>&1
    return
  fi
  timeout 1 bash -c "echo >/dev/tcp/127.0.0.1/${port}" 2>/dev/null
}

pick_free_port() {
  local min max p
  min="$(policy_port_min)"
  max="$(policy_port_max)"
  for ((p = min; p <= max; p++)); do
    if port_forbidden "$p"; then
      continue
    fi
    if ! port_listening "$p"; then
      echo "$p"
      return 0
    fi
  done
  return 1
}

validate_port_choice() {
  local port="$1"
  local label="${2:-port}"
  if ! [[ "$port" =~ ^[0-9]+$ ]]; then
    echo "invalid ${label}: not a number" >&2
    return 2
  fi
  if ! port_in_range "$port"; then
    echo "invalid ${label}: ${port} outside range" >&2
    return 2
  fi
  if port_forbidden "$port"; then
    echo "invalid ${label}: ${port} is forbidden" >&2
    return 2
  fi
  if port_listening "$port"; then
    echo "invalid ${port}: already in use" >&2
    return 2
  fi
  return 0
}

_check_registry=()
_post_teardown_registry=()
VERIFY_DB_UP="${VERIFY_DB_UP:-false}"
VERIFY_BACKEND_LAUNCHED="${VERIFY_BACKEND_LAUNCHED:-false}"
VERIFY_FRONTEND_LAUNCHED="${VERIFY_FRONTEND_LAUNCHED:-false}"

register() {
  local id="$1" suite="$2" dep="$3" func="$4" desc="$5"
  _check_registry+=("${id}|${suite}|${dep}|${func}|${desc}")
}

register_after_teardown() {
  local id="$1" suite="$2" func="$3" desc="$4"
  _post_teardown_registry+=("${id}|${suite}|${func}|${desc}")
}

ensure_backend_started() {
  if [[ "${VERIFY_BACKEND_LAUNCHED}" == true ]]; then
    return 0
  fi
  if ! "${VERIFY_SKILL}/scripts/launch.sh"; then
    return 1
  fi
  VERIFY_BACKEND_LAUNCHED=true
  export VERIFY_BACKEND_LAUNCHED
}

ensure_frontend_started() {
  if [[ "${VERIFY_FRONTEND_LAUNCHED}" == true ]]; then
    return 0
  fi
  if ! "${VERIFY_SKILL}/scripts/frontend-up.sh"; then
    return 1
  fi
  VERIFY_FRONTEND_LAUNCHED=true
  export VERIFY_FRONTEND_LAUNCHED
}

record_check() {
  local id="$1" result="$2" expected="$3" actual="$4" evidence="$5" note="${6:-}"
  local sanitize
  sanitize() { printf '%s' "$1" | tr '\n\t' '  '; }
  printf '%s\t%s\t%s\t%s\t%s\t%s\n' \
    "$(sanitize "$id")" "$(sanitize "$result")" "$(sanitize "$expected")" \
    "$(sanitize "$actual")" "$(sanitize "$evidence")" "$(sanitize "$note")" >>"${VERIFY_OUT}/checks.tsv"
}

record() {
  local msg="$1"
  echo "[$(date -Iseconds)] $msg" >>"${VERIFY_OUT}/verify.log"
}

http() {
  local method="$1" url="$2" header_file="${3:-}" body_file="${4:-}" out_dir="${5:-${VERIFY_OUT}/http}" slug="${6:-}"
  mkdir -p "$out_dir"
  if [[ -z "$slug" ]]; then
    slug="$(echo "${method}-${url}" | sed 's/[^a-zA-Z0-9]/_/g' | head -c 80)"
  fi
  local base="${out_dir}/${slug}"
  local -a curl_args=(-sS -D "${base}.headers" -o "${base}.body" -w '%{http_code}' -X "$method")
  if [[ -n "$header_file" && -f "$header_file" ]]; then
    while IFS= read -r line || [[ -n "$line" ]]; do
      [[ -z "$line" ]] && continue
      curl_args+=(-H "$line")
    done <"$header_file"
  fi
  if [[ -n "$body_file" && -f "$body_file" ]]; then
    curl_args+=(-d "@${body_file}")
  fi
  local code
  code="$(curl "${curl_args[@]}" "$url" 2>>"${VERIFY_OUT}/verify.log")" || true
  {
    echo "HTTP/1.1 ${code}"
    echo "url: ${url}"
    echo "method: ${method}"
  } >"${base}.status"
  echo "$code"
}

expect_status() {
  local id="$1" expected="$2" actual="$3" evidence="${4:-}"
  if [[ "$actual" == "$expected" ]]; then
    record_check "$id" pass "$expected" "$actual" "$evidence"
    return 0
  fi
  record_check "$id" fail "$expected" "$actual" "$evidence"
  return 1
}

expect_header() {
  local id="$1" header_name="$2" expected="$3" header_file="$4"
  local actual
  actual="$(grep -i "^${header_name}:" "$header_file" 2>/dev/null | head -1 | sed 's/^[^:]*:[[:space:]]*//' | tr -d '\r')"
  if [[ "$actual" == "$expected" ]]; then
    record_check "$id" pass "${header_name}=${expected}" "${header_name}=${actual}" "$header_file"
    return 0
  fi
  record_check "$id" fail "${header_name}=${expected}" "${header_name}=${actual:-<missing>}" "$header_file"
  return 1
}

expect_json() {
  local id="$1" json_file="$2" jq_path="$3" expected="$4"
  local actual
  if ! actual="$(python3 - "$json_file" "$jq_path" <<'PY'
import json, sys
path, key = sys.argv[1], sys.argv[2]
with open(path) as f:
    data = json.load(f)
cur = data
for part in key.split("."):
    if part == "":
        continue
    if isinstance(cur, list) and part.isdigit():
        cur = cur[int(part)]
    else:
        cur = cur[part]
print(cur)
PY
)"; then
    record_check "$id" fail "$expected" "<parse error>" "$json_file"
    return 1
  fi
  if [[ "$actual" == "$expected" ]]; then
    record_check "$id" pass "$expected" "$actual" "$json_file"
    return 0
  fi
  record_check "$id" fail "$expected" "$actual" "$json_file"
  return 1
}

db_query() {
  local sql_file="$1" out_base="${2:-}"
  mkdir -p "${VERIFY_OUT}/sql"
  local base
  if [[ -z "$out_base" ]]; then
    base="${VERIFY_OUT}/sql/$(basename "$sql_file" .sql)"
  else
    base="${VERIFY_OUT}/sql/${out_base}"
  fi
  cp "$sql_file" "${base}.sql"
  if ! PGPASSWORD="${VERIFY_DB_PASSWORD}" psql -h 127.0.0.1 -p "${VERIFY_DB_PORT}" -U "${VERIFY_DB_USER}" -d "${VERIFY_DB_NAME}" \
    -v ON_ERROR_STOP=1 -f "$sql_file" >"${base}.out" 2>"${base}.err"; then
    cat "${base}.out" "${base}.err" >"${base}.combined"
    return 1
  fi
  cat "${base}.out" "${base}.err" >"${base}.combined"
  echo "${base}.combined"
}

state_read() {
  python3 - "$VERIFY_STATE_FILE" "$1" <<'PY'
import json, sys
path, key = sys.argv[1], sys.argv[2]
with open(path) as f:
    data = json.load(f)
keys = key.split(".")
v = data
for k in keys:
    v = v[k]
print(v)
PY
}

state_write() {
  python3 - "$VERIFY_STATE_FILE" "$1" "$2" <<'PY'
import json, sys
path, key, val = sys.argv[1], sys.argv[2], sys.argv[3]
with open(path) as f:
    data = json.load(f)
keys = key.split(".")
ref = data
for k in keys[:-1]:
    ref = ref.setdefault(k, {})
try:
    ref[keys[-1]] = json.loads(val)
except json.JSONDecodeError:
    ref[keys[-1]] = val
with open(path, "w") as f:
    json.dump(data, f, indent=2)
PY
}

init_state_file() {
  if [[ ! -f "$VERIFY_STATE_FILE" ]]; then
    echo '{"backendPid":null,"frontendPid":null,"dbContainer":null,"backendPort":null,"frontendPort":null}' >"$VERIFY_STATE_FILE"
  fi
}

_suite_matches() {
  local check_suite="$1" run_suite="$2"
  [[ "$run_suite" == "all" || "$check_suite" == "$run_suite" || "$check_suite" == "all" ]]
}

VERIFY_KEYCLOAK_COMPOSE_PROJECT="${VERIFY_KEYCLOAK_COMPOSE_PROJECT:-application-ledger-verify}"

verify_compose() {
  docker compose -f "${VERIFY_ROOT}/compose.yaml" -p "${VERIFY_KEYCLOAK_COMPOSE_PROJECT}" "$@"
}

keycloak_issuer_ready() {
  local code
  code="$(curl -s -o /dev/null -w '%{http_code}' "http://127.0.0.1:5673/realms/application-ledger/.well-known/openid-configuration" 2>/dev/null || echo 000)"
  [[ "$code" == "200" ]]
}

ensure_verify_keycloak() {
  local log="$1"
  if keycloak_issuer_ready; then
    record "UI: keycloak reuse (issuer ready)"
    return 0
  fi
  record "UI: keycloak up"
  if ! verify_compose up -d keycloak >>"$log" 2>&1; then
    return 1
  fi
  state_write keycloakStartedByVerify true
  state_write keycloakComposeProject "\"${VERIFY_KEYCLOAK_COMPOSE_PROJECT}\""
  local cid status
  cid="$(verify_compose ps -q keycloak)"
  status="missing"
  for _ in $(seq 1 90); do
    status="$(docker inspect --format '{{if .State.Health}}{{.State.Health.Status}}{{else}}none{{end}}' "$cid" 2>/dev/null || echo missing)"
    if [[ "$status" == "healthy" ]]; then
      return 0
    fi
    sleep 2
  done
  verify_compose logs keycloak >>"$log" 2>&1 || true
  return 1
}

teardown_verify_keycloak() {
  local started
  started="$(state_read keycloakStartedByVerify 2>/dev/null || echo false)"
  if [[ "${started,,}" != "true" ]]; then
    return 0
  fi
  local project
  project="$(state_read keycloakComposeProject 2>/dev/null || echo "${VERIFY_KEYCLOAK_COMPOSE_PROJECT}")"
  project="${project//\"/}"
  record "stopping keycloak compose project ${project}"
  docker compose -f "${VERIFY_ROOT}/compose.yaml" -p "$project" down >>"${VERIFY_OUT}/keycloak.log" 2>&1 || true
}
