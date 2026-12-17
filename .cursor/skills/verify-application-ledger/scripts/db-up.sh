#!/usr/bin/env bash
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
# shellcheck source=lib/common.sh
source "${SCRIPT_DIR}/lib/common.sh"

init_state_file

sha="$(git -C "${VERIFY_ROOT}" rev-parse --short=7 HEAD)"
ts="$(date +%Y%m%d%H%M%S)"
name="verify-al-db-${sha}-${ts}"
image="$(python3 -c "import json; print(json.load(open('${VERIFY_POLICY_FILE}'))['db']['image'])")"
user="$(python3 -c "import json; print(json.load(open('${VERIFY_POLICY_FILE}'))['db']['username'])")"
pass="$(python3 -c "import json; print(json.load(open('${VERIFY_POLICY_FILE}'))['db']['password'])")"
db="$(python3 -c "import json; print(json.load(open('${VERIFY_POLICY_FILE}'))['db']['database'])")"

record "starting postgres container ${name}"
cid="$(docker run -d --name "$name" -p 127.0.0.1::5432 \
  -e POSTGRES_USER="$user" -e POSTGRES_PASSWORD="$pass" -e POSTGRES_DB="$db" \
  "$image" 2>>"${VERIFY_OUT}/db.log")"
port="$(docker port "$cid" 5432/tcp | sed -n 's/.*:\([0-9]*\)$/\1/p' | head -1)"

export VERIFY_DB_CONTAINER="$name"
export VERIFY_DB_PORT="$port"
export VERIFY_DB_USER="$user"
export VERIFY_DB_PASSWORD="$pass"
export VERIFY_DB_NAME="$db"

state_write dbContainer "\"$name\""
state_write dbPort "$port"
state_write dbUser "\"$user\""
state_write dbPassword "\"$pass\""
state_write dbName "\"$db\""

for _ in $(seq 1 60); do
  if PGPASSWORD="$pass" psql -h 127.0.0.1 -p "$port" -U "$user" -d "$db" -c 'SELECT 1' >>"${VERIFY_OUT}/db.log" 2>&1; then
    record "postgres ready on port ${port}"
    echo "export VERIFY_DB_PORT=${port}"
    echo "export VERIFY_DB_USER=${user}"
    echo "export VERIFY_DB_PASSWORD=${pass}"
    echo "export VERIFY_DB_NAME=${db}"
    exit 0
  fi
  sleep 1
done
record "postgres failed to become ready"
exit 1
