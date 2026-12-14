#!/usr/bin/env bash
# Smoke test for a running Analyse SG HDB: the local jar (make run), a container, or the deployed site.
#
#   scripts/smoke.sh [--insecure] BASE_URL
#
#   scripts/smoke.sh http://localhost:8080
#   scripts/smoke.sh --insecure https://localhost:8443     # make run-https (self-signed certificate)
#   scripts/smoke.sh https://<id>.cloudfront.net
#
# --insecure passes -k to curl, so a self-signed certificate is accepted.
# Prints one PASS or FAIL line per check. Exit status: 0 when every check passed, 1 when any failed, 2 on bad usage.
# Needs only bash and curl (it also runs on the bash 3.2 that macOS ships).

set -u

ASK_QUESTION="Which towns rose most since 2020?"
ASK_TIMEOUT=30 # seconds the Ask run has to reach COMPLETED

usage() {
  echo "usage: $0 [--insecure] BASE_URL" >&2
  exit 2
}

INSECURE=""
BASE_URL=""
while [ $# -gt 0 ]; do
  case "$1" in
    --insecure) INSECURE=1 ;;
    -*) usage ;;
    *) [ -z "$BASE_URL" ] || usage; BASE_URL=$1 ;;
  esac
  shift
done
[ -n "$BASE_URL" ] || usage
BASE_URL=${BASE_URL%/}

WORK=$(mktemp -d "${TMPDIR:-/tmp}/hdb-smoke.XXXXXX") || exit 2
trap 'rm -rf "$WORK"' EXIT
BODY=$WORK/body
ERR=$WORK/err

PASSED=0
FAILED=0
pass() { PASSED=$((PASSED + 1)); echo "PASS  $1"; }
fail() { FAILED=$((FAILED + 1)); echo "FAIL  $1: $2"; }

# http PATH [JSON]: GET PATH, or POST the JSON when one is given.
# Sets HTTP_CODE (000 when curl itself failed), CONTENT_TYPE and CURL_ERROR; the response body is left in $BODY.
http() {
  local path=$1 json=${2-} out rc
  : > "$BODY"
  if [ -n "$json" ]; then
    set -- -H 'Content-Type: application/json' --data "$json" "$BASE_URL$path"
  else
    set -- "$BASE_URL$path"
  fi
  out=$(curl -sS ${INSECURE:+-k} --max-time 30 -o "$BODY" -w '%{http_code} %{content_type}' "$@" 2>"$ERR")
  rc=$?
  HTTP_CODE=""
  CONTENT_TYPE=""
  read -r HTTP_CODE CONTENT_TYPE <<< "$out"
  HTTP_CODE=${HTTP_CODE:-000}
  CURL_ERROR=""
  if [ "$rc" -ne 0 ]; then
    CURL_ERROR=$(head -n 1 "$ERR" | cut -c 1-200)
    CURL_ERROR=${CURL_ERROR:-"curl exit $rc"}
  fi
}

# why: a short explanation of what the last request returned, for a FAIL line.
why() {
  if [ -n "$CURL_ERROR" ]; then
    echo "$CURL_ERROR"
  else
    echo "HTTP $HTTP_CODE ${CONTENT_TYPE:+($CONTENT_TYPE) }$(head -c 100 "$BODY" | tr '\r\n' '  ')"
  fi
}

# check_ready: Actuator's readiness probe reports UP.
check_ready() {
  local name="readiness is UP"
  http /actuator/health/readiness
  if [ "$HTTP_CODE" = 200 ] && grep -Eq '"status" *: *"UP"' "$BODY"; then
    pass "$name"
  else
    fail "$name" "$(why)"
  fi
}

# check_positive NAME PATH FIELD: GET PATH and require the JSON number FIELD to be greater than zero.
check_positive() {
  local name=$1 path=$2 field=$3 value
  http "$path"
  if [ "$HTTP_CODE" != 200 ]; then
    fail "$name" "$(why)"
    return
  fi
  value=$(sed -nE 's/.*"'"$field"'" *: *(-?[0-9]+).*/\1/p' "$BODY" | head -n 1)
  if [ -n "$value" ] && [ "$value" -gt 0 ]; then
    pass "$name ($field=$value)"
  else
    fail "$name" "$field is ${value:-missing}"
  fi
}

# check_insights: the list of facts is not empty.
check_insights() {
  local name="/api/insights is a non-empty list"
  http /api/insights
  if [ "$HTTP_CODE" = 200 ] && [ "$(tr -d '[:space:]' < "$BODY" | head -c 2)" = '[{' ]; then
    pass "$name"
  else
    fail "$name" "$(why)"
  fi
}

# check_page PATH: an exported page answers 200 with HTML (deep links must not 404).
check_page() {
  local path=$1 name="page $1 is HTML"
  http "$path"
  if [ "$HTTP_CODE" = 200 ] && printf '%s' "$CONTENT_TYPE" | grep -qi '^text/html' && grep -qi '<html' "$BODY"; then
    pass "$name"
  else
    fail "$name" "$(why)"
  fi
}

# check_ask: submit a question, then poll the run until it is COMPLETED.
check_ask() {
  local name="Ask run completes within ${ASK_TIMEOUT}s" id status="" deadline
  http /api/ask "{\"question\":\"$ASK_QUESTION\"}"
  if [ "$HTTP_CODE" != 202 ]; then
    fail "$name" "POST /api/ask: $(why)"
    return
  fi
  id=$(sed -nE 's/.*"id" *: *"([^"]+)".*/\1/p' "$BODY" | head -n 1)
  if [ -z "$id" ]; then
    fail "$name" "POST /api/ask returned no run id"
    return
  fi
  deadline=$((SECONDS + ASK_TIMEOUT))
  while [ "$SECONDS" -lt "$deadline" ]; do
    http "/api/ask/$id"
    if [ "$HTTP_CODE" = 200 ]; then
      # The run's own status is the first "status" in the body (a finished result repeats it further down).
      status=$(grep -Eo '"status" *: *"[A-Z_]+"' "$BODY" | head -n 1 | sed -E 's/.*"([A-Z_]+)"$/\1/')
      case "$status" in
        COMPLETED) pass "$name (run $id)"; return ;;
        CANNOT_ANSWER | FAILED) fail "$name" "run $id ended as $status"; return ;;
      esac
    else
      status="HTTP $HTTP_CODE"
    fi
    sleep 1
  done
  fail "$name" "run $id is still ${status:-unknown} after ${ASK_TIMEOUT}s"
}

echo "Smoke test: $BASE_URL"
check_ready
check_positive "/api/meta has rows" /api/meta rows
check_positive "/api/summary has transactions" /api/summary transactions
check_insights
check_page /
check_page /insights
check_page /ask
check_ask

echo
echo "$PASSED passed, $FAILED failed"
[ "$FAILED" -eq 0 ] || exit 1
