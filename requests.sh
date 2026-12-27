#!/usr/bin/env bash
# Run against a disposable database. Every run registers new accounts.
set -euo pipefail
umask 077
: "${ADMIN_USERNAME:?Set ADMIN_USERNAME}" "${ADMIN_PASSWORD:?Set ADMIN_PASSWORD}"
BASE_URL="${BASE_URL:-http://localhost:8080}"
for tool in curl jq openssl; do
  command -v "$tool" >/dev/null || { echo "Required: $tool" >&2; exit 1; }
done
work=$(mktemp -d)
trap 'rm -f -- "$work"/*.cookies "$work"/*.token "$work"/response; rmdir "$work"' EXIT
response="$work/response"
run=$(openssl rand -hex 5)
password=$(openssl rand -hex 16)

# One cookie jar and CSRF token per account. Never echo credentials or cookies.
request() {
  local who=$1 method=$2 path=$3 expected=$4
  shift 4
  local status jar="$work/$who.cookies"
  local -a args=()
  if [[ "$method" != GET && -f "$work/$who.token" ]]; then
    args+=(-H "X-CSRF-TOKEN: $(<"$work/$who.token")")
  fi
  if [[ $# -gt 0 && "$1" != -* ]]; then
    args+=(-H 'Content-Type: application/json' --data-binary "$1")
    shift
  fi
  status=$(curl -sS --max-time 15 -X "$method" -b "$jar" -c "$jar" \
    -o "$response" -w '%{http_code}' "${args[@]}" "$@" "$BASE_URL$path")
  if [[ "$status" != "$expected" ]]; then
    printf '[FAIL] %s %s %s expected %s, received %s\n' "$who" "$method" "$path" "$expected" "$status" >&2
    jq -r '.error // "Unexpected response"' "$response" >&2 || true
    exit 1
  fi
  printf '[PASS] %-6s %-6s %-3s %s\n' "$who" "$method" "$status" "$path"
}

field() { jq -er "$1" "$response" | tr -d '\r'; }
check() { jq -e "$@" "$response" >/dev/null || { echo "JSON assertion failed: $*" >&2; exit 1; }; }
csrf() {
  request "$1" GET /auth/csrf 200
  field '.token' > "$work/$1.token"
}
login() {
  csrf "$1"
  printf '%s' "$3" | request "$1" POST /auth/login 204 --data-urlencode "username=$2" --data-urlencode 'password@-'
  csrf "$1"
  request "$1" GET /auth/me 200
}
register() {
  csrf "$1"
  printf '{"username":"%s-%s","password":"%s"}' "$1" "$run" "$password" |
    request "$1" POST /auth/register 201 -H 'Content-Type: application/json' --data-binary @-
  check '.roles == ["USER"] and (has("password") | not)'
  login "$1" "$1-$run" "$password"
}

echo '--- Registration, authentication and CSRF ---'
request guest GET /clients 401
request guest POST /auth/register 403 '{}'
csrf guest
request guest POST /auth/login 401 --data 'username=unknown&password=wrong'
login admin "$ADMIN_USERNAME" "$ADMIN_PASSWORD"
check '.roles | index("ADMIN") != null'
register alice
alice=$(field .id)
register bob
bob=$(field .id)
register coach
coach=$(field .id)
request guest POST /auth/register 409 "{\"username\":\"ALICE-$run\",\"password\":\"duplicate-login\"}"
request guest POST /auth/register 400 "{\"username\":\"role-$run\",\"password\":\"example-only\",\"role\":\"ADMIN\"}"
request admin GET /admin/users 200
request alice GET /admin/users 403
request alice GET /trainers/me 403

echo '--- Trainer and client management ---'
a='{"name":"Ivan","specialty":"Crossfit","maxCapacity":1}'
b='{"name":"Anna","specialty":"Yoga","maxCapacity":2}'
c='{"name":"Maria","specialty":"Yoga","maxCapacity":3}'
basic='{"name":"Alice","type":"BASIC"}'
premium='{"name":"Bob","type":"PREMIUM"}'
request alice POST /trainers 403 "$a"
request admin POST /trainers 201 "$a"
ta=$(field .id)
request admin POST /trainers 201 "$b"
tb=$(field .id)
request admin POST /trainers 201 "$c"
tc=$(field .id)
request admin PUT "/admin/trainers/$ta/user" 204 "{\"userId\":\"$coach\"}"
request coach GET /auth/me 401
login coach "coach-$run" "$password"
check '.roles | index("TRAINER") != null'
request coach PATCH /trainers/me 200 '{"specialty":"Crossfit"}'
request alice POST /clients 201 "$basic"
ca=$(field .id)
request bob POST /clients 403 "$premium"
request bob POST /clients 201 '{"name":"Bob","type":"BASIC"}'
cb=$(field .id)
request admin PUT "/clients/$cb" 200 "$premium"
request alice GET '/clients?type=basic' 200
check --arg id "$ca" 'length == 1 and .[0].id == $id'
request admin GET /clients 200
request alice GET '/trainers?specialty=crossfit' 200
check --arg id "$ta" 'any(.[]; .id == $id)'
request bob GET "/clients/$ca" 404
request bob PUT "/clients/$ca" 404 "$basic"
request bob DELETE "/clients/$ca" 404
request alice PUT "/clients/$ca" 403 "$premium"
request alice PUT "/clients/$ca" 400 "{\"name\":\"Alice\",\"type\":\"BASIC\",\"ownerId\":\"$bob\"}"
request alice GET "/clients/$ca" 200
check '.name == "Alice" and .type == "BASIC" and .version == 0'

echo '--- Visibility, capacity, notes and optimistic versions ---'
request alice POST "/clients/$ca/book?trainerId=$ta" 201 '{"notes":"Private note"}'
ba=$(field .id)
request alice POST "/clients/$ca/book?trainerId=$tb" 409
request bob POST "/clients/$cb/book?trainerId=$ta" 409
request bob GET "/trainers/$ta" 200
check '.activeBookings == 1 and .availableSlots == 0 and (.bookings | length) == 0'
request bob GET "/bookings/$ba" 404
request bob DELETE "/bookings/$ba" 404
request coach GET /trainers/me/clients 200
check --arg id "$ca" 'length == 1 and .[0].id == $id and (.[0] | has("bookings") | not)'
request coach GET /trainers/me/bookings 200
request coach POST "/bookings/$ba/comments" 201 '{"body":"Coach only"}'
request alice GET "/bookings/$ba/comments" 403
request coach PUT "/bookings/$ba" 403 "{\"trainerId\":\"$tb\"}"
request alice GET "/bookings/$ba" 200
check '.notes == "Private note"'
move="{\"trainerId\":\"$tb\",\"notes\":\"Updated\",\"version\":0}"
request alice PUT "/bookings/$ba" 200 "$move"
check '.version == 1'
request alice PUT "/bookings/$ba" 409 "$move"
request coach DELETE "/bookings/$ba" 404
request bob POST "/clients/$cb/book?trainerId=$tb" 201
bb=$(field .id)
request bob POST "/clients/$cb/book?trainerId=$tb" 409
request admin PUT "/trainers/$tb" 409 '{"name":"Anna","specialty":"Yoga","maxCapacity":2,"active":false}'
request admin PUT "/trainers/$tb" 409 '{"name":"Anna","specialty":"Yoga","maxCapacity":1}'
request admin PUT "/trainers/$tb" 200 '{"name":"Ann","specialty":"Yoga","maxCapacity":2,"version":0}'
request admin PUT "/trainers/$tb" 409 '{"name":"Ann","specialty":"Yoga","maxCapacity":2,"version":0}'
request alice PUT "/clients/$ca" 200 '{"name":"Alice A","type":"BASIC","version":0}'
request alice PUT "/clients/$ca" 409 '{"name":"Alice A","type":"BASIC","version":0}'

echo '--- Bulk transfer and revocation ---'
request alice POST "/trainers/$tb/transfer-bookings?toTrainerId=$tc" 403
request admin POST "/trainers/$tb/transfer-bookings?toTrainerId=$ta" 409
request admin GET "/trainers/$tb" 200
check '.active and .activeBookings == 2'
request admin POST "/trainers/$tb/transfer-bookings?toTrainerId=$tc" 200
check '.transferredCount == 2 and .fromTrainer.active == false'
request admin PUT "/trainers/$tb" 200 "$b"
check '.active == false'
request bob POST "/clients/$cb/book?trainerId=$tb" 409
request bob POST "/clients/$cb/book?trainerId=$ta" 201
request admin PUT "/clients/$cb" 409 "$basic"
request bob DELETE "/bookings/$bb" 204
request admin PUT "/admin/clients/$ca/owner" 204 "{\"userId\":\"$bob\"}"
request alice GET "/bookings/$ba" 404
request bob GET "/bookings/$ba" 200
request admin DELETE "/admin/trainers/$ta/user" 204
request coach GET /trainers/me 401
request admin PATCH "/admin/users/$alice/status" 200 '{"enabled":false}'
request alice GET /auth/me 401
request admin PATCH "/admin/users/$alice/status" 200 '{"enabled":true}'
request admin GET /admin/audit 200
check 'any(.[]; .action == "CLIENT_OWNER_CHANGED")'

echo '--- Validation, unsupported requests and cascading deletes ---'
request admin GET /clientsx 404
request admin GET /trainersx 404
request admin GET /clients/missing 404
request admin GET /trainers/missing 404
request admin POST /trainers 400 '{"name":"","specialty":"Yoga","maxCapacity":0}'
request admin POST /clients 400 '{"name":"Bob","type":"UNKNOWN"}'
request admin GET '/clients?type=unknown' 400
request admin POST /clients 400 'null'
request admin POST /clients 400 '{'
request admin POST "/clients/$ca/book" 400
request admin DELETE /trainers 405
request admin GET /trainers 406 -H 'Accept: application/xml'
request admin POST /trainers 415 -H 'Content-Type: text/plain' --data "$a"
printf '%070000d' 0 | request admin POST /trainers 413 -H 'Content-Type: application/json' --data-binary @-
request bob DELETE "/clients/$cb" 204
request admin GET "/trainers/$ta" 200
check '.activeBookings == 0'
request admin DELETE "/trainers/$tc" 204
request bob GET "/bookings/$ba" 404
request bob DELETE "/clients/$ca" 204
request admin DELETE "/trainers/$tb" 204
request admin DELETE "/trainers/$ta" 204
request bob POST /auth/logout 204
request bob GET /auth/me 401
request admin POST /auth/logout 204
echo 'All checks passed.'
