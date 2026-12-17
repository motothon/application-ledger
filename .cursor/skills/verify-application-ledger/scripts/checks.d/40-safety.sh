check_s01() {
  local id="$1"
  local port label rc
  for port in 8080 4813 3000; do
    set +e
  validate_port_choice "$port" test >/dev/null 2>&1
    rc=$?
    set -e
    if [[ "$rc" -ne 2 ]]; then
      record_check "$id" fail "forbidden port $port rejected (exit 2)" "exit $rc" "validate_port_choice"
      return 1
    fi
  done
  # in-use port: backend is already listening in this phase
  set +e
  validate_port_choice "$VERIFY_BACKEND_PORT" test >/dev/null 2>&1
  rc=$?
  set -e
  if [[ "$rc" -ne 2 ]]; then
    record_check "$id" fail "in-use port rejected (exit 2)" "exit $rc" "validate_port_choice"
    return 1
  fi
  record_check "$id" pass "forbidden/in-use ports rejected" "exit 2 for each" "validate_port_choice"
  return 0
}

check_s02() {
  local id="$1"
  local bp fp cname
  bp="$(state_read backendPid 2>/dev/null || echo "")"
  fp="$(state_read frontendPid 2>/dev/null || echo "")"
  cname="$(state_read dbContainer 2>/dev/null || echo "")"
  local fail=0
  if [[ -n "$bp" && "$bp" != "null" ]] && kill -0 "$bp" 2>/dev/null; then
    fail=1
    record_check "$id" fail "backend pid gone" "pid $bp alive" "state.json"
    return 1
  fi
  if [[ -n "$fp" && "$fp" != "null" ]] && kill -0 "$fp" 2>/dev/null; then
    fail=1
    record_check "$id" fail "frontend pid gone" "pid $fp alive" "state.json"
    return 1
  fi
  if [[ -n "$cname" && "$cname" != "null" ]] && docker ps -a --format '{{.Names}}' | grep -qx "$cname"; then
    record_check "$id" fail "db container removed" "container $cname exists" "docker"
    return 1
  fi
  local bp_port fp_port
  bp_port="$(state_read backendPort 2>/dev/null || echo "")"
  fp_port="$(state_read frontendPort 2>/dev/null || echo "")"
  local _w
  for _w in $(seq 1 15); do
    local busy=0
    if [[ -n "$bp_port" && "$bp_port" != "null" ]] && port_listening "$bp_port"; then
      busy=1
    fi
    if [[ -n "$fp_port" && "$fp_port" != "null" ]] && port_listening "$fp_port"; then
      busy=1
    fi
    [[ "$busy" -eq 0 ]] && break
    sleep 1
  done
  if [[ -n "$bp_port" && "$bp_port" != "null" ]] && port_listening "$bp_port"; then
    record_check "$id" fail "backend port free" "port $bp_port listening" "ss/lsof"
    return 1
  fi
  if [[ -n "$fp_port" && "$fp_port" != "null" ]] && port_listening "$fp_port"; then
    record_check "$id" fail "frontend port free" "port $fp_port listening" "ss/lsof"
    return 1
  fi
  record_check "$id" pass "pids/containers/ports cleaned" "ok" "${VERIFY_STATE_FILE}"
  return 0
}

register S01 safety backend check_s01 "forbidden and in-use ports rejected"
register_after_teardown S02 safety check_s02 "teardown removes recorded pids and container"
