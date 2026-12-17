#!/usr/bin/env bash
set -euo pipefail

GATEWAY_URL="${GATEWAY_URL:-http://localhost:8080}"
CATALOG_URL="${CATALOG_URL:-http://localhost:8081}"
ENROLLMENT_URL="${ENROLLMENT_URL:-http://localhost:8082}"
ACHIEVEMENT_URL="${ACHIEVEMENT_URL:-http://localhost:8083}"
PAYMENT_URL="${PAYMENT_URL:-http://localhost:8085}"
REPORT_FILE="${REPORT_FILE:-lab5_verification_report.txt}"

PASSED=0; FAILED=0
STUDENT_TOKEN=""; TEACHER1_TOKEN=""; ADMIN_TOKEN=""

ok()   { echo "  [OK]   $1" | tee -a "$REPORT_FILE"; PASSED=$((PASSED+1)); }
fail() { echo "  [FAIL] $1" | tee -a "$REPORT_FILE"; FAILED=$((FAILED+1)); }
assert_eq() { [ "$2" = "$3" ] && ok "$1: $2" || fail "$1: got '$2', want '$3'"; }
assert_ge() { [ -n "$2" ] && [ "$2" -ge "$3" ] 2>/dev/null && ok "$1: $2 >= $3" || fail "$1: got '$2', want >= $3"; }
json_get() { python3 -c 'import sys,json; d=json.loads(sys.stdin.read()); cur=d
for k in sys.argv[1].split("."):
  cur = cur[int(k)] if isinstance(cur,list) else cur.get(k)
print("" if cur is None else ("true" if cur is True else ("false" if cur is False else cur)))' "$1" 2>/dev/null || true; }

wait_service() { local n="$1" u="$2" r="${3:-35}"
  for _ in $(seq 1 "$r"); do
    code=$(curl -s -o /dev/null -w "%{http_code}" --max-time 2 "${u}/actuator/health" || echo "000")
    [ "$code" = "200" ] && return 0; sleep 1; done
  echo "[ОШИБКА] ${n} недоступен" >&2; return 1; }

check_all() {
  wait_service gateway "$GATEWAY_URL" 10
  wait_service catalog "$CATALOG_URL" 10
  wait_service enrollment "$ENROLLMENT_URL" 10
  wait_service achievement "$ACHIEVEMENT_URL" 10
  wait_service payment "$PAYMENT_URL" 10
}

issue_tokens() {
  STUDENT_TOKEN=$(curl -fsS -X POST "$GATEWAY_URL/auth/token" -H 'Content-Type: application/json' -d '{"userId":101,"role":"STUDENT"}' | json_get token)
  TEACHER1_TOKEN=$(curl -fsS -X POST "$GATEWAY_URL/auth/token" -H 'Content-Type: application/json' -d '{"userId":201,"role":"TEACHER"}' | json_get token)
  ADMIN_TOKEN=$(curl -fsS -X POST "$GATEWAY_URL/auth/token" -H 'Content-Type: application/json' -d '{"userId":1,"role":"ADMIN"}' | json_get token)
}

reset_all() {
  curl -fsS -X POST "$CATALOG_URL/api/debug/reset-db" >/dev/null
  curl -fsS -X POST "$PAYMENT_URL/api/debug/reset-db" >/dev/null
  curl -fsS -X POST "$ENROLLMENT_URL/api/debug/reset-db" >/dev/null
  curl -fsS -X POST "$ACHIEVEMENT_URL/api/debug/reset-db" >/dev/null
}

poll_saga() { local id="$1" exp="$2" tmo="${3:-15}" r=""
  for _ in $(seq 1 "$tmo"); do
    r=$(curl -fsS -H "Authorization: Bearer $STUDENT_TOKEN" "$GATEWAY_URL/api/sagas/$id" 2>/dev/null || true)
    [ "$(echo "$r" | json_get state)" = "$exp" ] && { echo "$r"; return 0; }
    sleep 1; done
  echo "$r"
}

task_1_5() {
  echo -e "\n=== [1-5] Saga SUCCESS / DECLINED ===" | tee -a "$REPORT_FILE"; reset_all
  r=$(curl -fsS -X POST "$GATEWAY_URL/api/enrollments/paid"       -H "Authorization: Bearer $STUDENT_TOKEN" -H "Content-Type: application/json"       -H "Idempotency-Key: ok-1" -d '{"courseId":1,"userId":101,"paymentMode":"SUCCESS"}')
  s=$(echo "$r" | json_get sagaId); end=$(poll_saga "$s" CONFIRMED 10)
  assert_eq "Saga CONFIRMED" "$(echo "$end" | json_get state)" "CONFIRMED"
  assert_eq "seatReserved" "$(echo "$end" | json_get seatReserved)" "true"
  assert_eq "paymentDebited" "$(echo "$end" | json_get paymentDebited)" "true"
  curl -fsS -X POST "$ENROLLMENT_URL/api/debug/sagas/$s/replay-command?type=RESERVE" >/dev/null
  curl -fsS -X POST "$ENROLLMENT_URL/api/debug/sagas/$s/replay-command?type=DEBIT" >/dev/null
  sleep 2
  cs=$(curl -fsS "$CATALOG_URL/api/debug/stats"); ps=$(curl -fsS "$PAYMENT_URL/api/debug/stats")
  assert_ge "Catalog dup >=1" "$(echo "$cs" | json_get duplicateCommandsIgnored)" 1
  assert_eq "Catalog reserved=1" "$(echo "$cs" | json_get reservationsReserved)" "1"
  assert_eq "Payment paid=1" "$(echo "$ps" | json_get paidCount)" "1"

  r=$(curl -fsS -X POST "$GATEWAY_URL/api/enrollments/paid"       -H "Authorization: Bearer $STUDENT_TOKEN" -H "Content-Type: application/json"       -H "Idempotency-Key: dec-1" -d '{"courseId":1,"userId":101,"paymentMode":"DECLINED"}')
  s=$(echo "$r" | json_get sagaId); end=$(poll_saga "$s" CANCELLED 10)
  assert_eq "Saga CANCELLED" "$(echo "$end" | json_get state)" "CANCELLED"
  assert_eq "seatReleased" "$(echo "$end" | json_get seatReleased)" "true"
}

task_6() {
  echo -e "\n=== [6] Timeout / late success ===" | tee -a "$REPORT_FILE"; reset_all
  r=$(curl -fsS -X POST "$GATEWAY_URL/api/enrollments/paid"       -H "Authorization: Bearer $STUDENT_TOKEN" -H "Content-Type: application/json"       -H "Idempotency-Key: to-1"       -d '{"courseId":1,"userId":101,"paymentMode":"DELAYED","paymentDelayMs":4000,"paymentTimeoutMs":1500}')
  s=$(echo "$r" | json_get sagaId)
  sleep 2
  mid=$(curl -fsS -H "Authorization: Bearer $STUDENT_TOKEN" "$GATEWAY_URL/api/sagas/$s")
  assert_eq "timedOut" "$(echo "$mid" | json_get timedOut)" "true"
  end=$(poll_saga "$s" CANCELLED 10)
  assert_eq "CANCELLED" "$(echo "$end" | json_get state)" "CANCELLED"
  assert_eq "paymentRefunded" "$(echo "$end" | json_get paymentRefunded)" "true"
}

task_7() {
  echo -e "\n=== [7] MANUAL_REVIEW + restart ===" | tee -a "$REPORT_FILE"; reset_all
  curl -fsS -X POST "$PAYMENT_URL/api/debug/config?refundEnabled=false" >/dev/null
  r=$(curl -fsS -X POST "$GATEWAY_URL/api/enrollments/paid"       -H "Authorization: Bearer $STUDENT_TOKEN" -H "Content-Type: application/json"       -H "Idempotency-Key: mr-1"       -d '{"courseId":1,"userId":101,"paymentMode":"DELAYED","paymentDelayMs":3000,"paymentTimeoutMs":1200}')
  s=$(echo "$r" | json_get sagaId); end=$(poll_saga "$s" MANUAL_REVIEW 15)
  assert_eq "MANUAL_REVIEW" "$(echo "$end" | json_get state)" "MANUAL_REVIEW"
  assert_eq "attempts=3" "$(echo "$end" | json_get compensationAttempts)" "3"
  curl -fsS -X POST "$PAYMENT_URL/api/debug/config?refundEnabled=true" >/dev/null

  r=$(curl -fsS -X POST "$GATEWAY_URL/api/enrollments/paid"       -H "Authorization: Bearer $STUDENT_TOKEN" -H "Content-Type: application/json"       -H "Idempotency-Key: rs-1"       -d '{"courseId":1,"userId":101,"paymentMode":"DELAYED","paymentDelayMs":9000,"paymentTimeoutMs":30000}')
  s=$(echo "$r" | json_get sagaId); sleep 3
  if command -v docker >/dev/null 2>&1 && [ -f docker-compose.yml ]; then
    docker compose restart enrollment >/dev/null || true
    wait_service enrollment "$ENROLLMENT_URL" 35
  fi
  end=$(poll_saga "$s" CONFIRMED 15)
  assert_eq "restart -> CONFIRMED" "$(echo "$end" | json_get state)" "CONFIRMED"
}

task_8_11() {
  echo -e "\n=== [8-11] JWT / RBAC / X-Role ===" | tee -a "$REPORT_FILE"; reset_all
  code=$(curl -s -o /dev/null -w "%{http_code}" -H "API-Version: 1.0" "$GATEWAY_URL/api/enrollment-offers?courseId=1")
  assert_eq "Без JWT -> 401" "$code" "401"

  bad=$(curl -fsS -X POST "$GATEWAY_URL/auth/token" -H 'Content-Type: application/json'         -d '{"userId":101,"role":"STUDENT","ttlSeconds":-60}' | json_get token)
  code=$(curl -s -o /dev/null -w "%{http_code}" -H "Authorization: Bearer $bad" -H "API-Version: 1.0" "$GATEWAY_URL/api/enrollment-offers?courseId=1")
  assert_eq "Просроченный -> 401" "$code" "401"

  code=$(curl -s -o /dev/null -w "%{http_code}" -X POST "$GATEWAY_URL/api/enrollments/paid"         -H "Authorization: Bearer $STUDENT_TOKEN" -H "Content-Type: application/json"         -d '{"courseId":1,"userId":102}')
  assert_eq "STUDENT чужого -> 403" "$code" "403"

  code=$(curl -s -o /dev/null -w "%{http_code}" -X PUT "$GATEWAY_URL/api/courses/1"         -H "Authorization: Bearer $TEACHER1_TOKEN" -H "Content-Type: application/json"         -d '{"title":"SBM","price":12000}')
  assert_eq "TEACHER свой -> 200" "$code" "200"

  code=$(curl -s -o /dev/null -w "%{http_code}" -X PUT "$GATEWAY_URL/api/courses/2"         -H "Authorization: Bearer $TEACHER1_TOKEN" -H "Content-Type: application/json"         -d '{"title":"Hack"}')
  assert_eq "TEACHER чужой -> 403" "$code" "403"

  code=$(curl -s -o /dev/null -w "%{http_code}" -X PUT "$CATALOG_URL/api/courses/1"         -H "Content-Type: application/json" -d '{"title":"Bypass"}')
  assert_eq "Прямой без JWT -> 401" "$code" "401"

  code=$(curl -s -o /dev/null -w "%{http_code}" -X PUT "$CATALOG_URL/api/courses/1"         -H "Authorization: Bearer $STUDENT_TOKEN" -H "X-Role: ADMIN"         -H "Content-Type: application/json" -d '{"title":"Spoof"}')
  assert_eq "STUDENT+X-Role -> 403" "$code" "403"
}

task_12() {
  echo -e "\n=== [12] EnrollmentConfirmed + Достижение ===" | tee -a "$REPORT_FILE"; reset_all
  curl -fsS -X POST "$ACHIEVEMENT_URL/api/debug/config?crashBeforeAckOnce=true&resetCounters=true" >/dev/null
  curl -fsS -X POST "$GATEWAY_URL/api/enrollments/paid"       -H "Authorization: Bearer $STUDENT_TOKEN" -H "Content-Type: application/json"       -H "Idempotency-Key: ach-dec" -d '{"courseId":1,"userId":101,"paymentMode":"DECLINED"}' >/dev/null
  sleep 2
  s=$(curl -fsS "$ACHIEVEMENT_URL/api/debug/stats")
  assert_eq "После DECLINED issuedOnConfirmedCount=0" "$(echo "$s" | json_get issuedOnConfirmedCount)" "0"

  curl -fsS -X POST "$GATEWAY_URL/api/enrollments/paid"       -H "Authorization: Bearer $STUDENT_TOKEN" -H "Content-Type: application/json"       -H "Idempotency-Key: ach-ok" -d '{"courseId":1,"userId":101,"paymentMode":"SUCCESS"}' >/dev/null
  sleep 3
  s=$(curl -fsS "$ACHIEVEMENT_URL/api/debug/stats")
  assert_ge "deliveryCount >= 2" "$(echo "$s" | json_get deliveryCount)" 2
  assert_eq "issued 1" "$(echo "$s" | json_get issuedOnConfirmedCount)" "1"
  assert_eq "inbox 1" "$(echo "$s" | json_get inboxCount)" "1"
}

task_13_17() {
  echo -e "\n=== [13-17] API 1.0/2.0 ===" | tee -a "$REPORT_FILE"; reset_all
  code=$(curl -s -o /dev/null -w "%{http_code}" -H "Authorization: Bearer $STUDENT_TOKEN" "$GATEWAY_URL/api/enrollment-offers?courseId=1")
  assert_eq "Без API-Version -> 400" "$code" "400"
  code=$(curl -s -o /dev/null -w "%{http_code}" -H "Authorization: Bearer $STUDENT_TOKEN" -H "API-Version: 3.0" "$GATEWAY_URL/api/enrollment-offers?courseId=1")
  assert_eq "3.0 -> 400" "$code" "400"

  t0=$(date +%s%3N)
  v1=$(curl -fsS -H "Authorization: Bearer $STUDENT_TOKEN" -H "API-Version: 1.0" "$GATEWAY_URL/api/enrollment-offers?courseId=1")
  t1=$(date +%s%3N)
  assert_ge "API 1.0 < 1000ms" "$((1000 - (t1 - t0)))" 0
  assert_eq "API 1.0 title" "$(echo "$v1" | json_get title)" "Spring Boot Microservices"

  t0=$(date +%s%3N)
  v2=$(curl -fsS -H "Authorization: Bearer $STUDENT_TOKEN" -H "API-Version: 2.0" "$GATEWAY_URL/api/enrollment-offers?courseId=1")
  t1=$(date +%s%3N)
  assert_ge "API 2.0 < 1000ms" "$((1000 - (t1 - t0)))" 0
  assert_eq "achievementAvailable=true" "$(echo "$v2" | json_get achievementAvailable)" "true"
  assert_eq "achievementCode" "$(echo "$v2" | json_get availableAchievement.achievementCode)" "COURSE_COMPLETED_1"

  curl -fsS -X POST "$ACHIEVEMENT_URL/api/debug/config?forcedStatus=503" >/dev/null
  deg=$(curl -fsS -H "Authorization: Bearer $STUDENT_TOKEN" -H "API-Version: 2.0" "$GATEWAY_URL/api/enrollment-offers?courseId=1")
  assert_eq "achievement unavailable -> achievementAvailable=false" "$(echo "$deg" | json_get achievementAvailable)" "false"
  curl -fsS -X POST "$ACHIEVEMENT_URL/api/debug/config?forcedStatus=0" >/dev/null

  curl -fsS -X POST "$CATALOG_URL/api/debug/config?forcedStatus=503" >/dev/null
  code=$(curl -s -o /dev/null -w "%{http_code}" -H "Authorization: Bearer $STUDENT_TOKEN" -H "API-Version: 2.0" "$GATEWAY_URL/api/enrollment-offers?courseId=1")
  assert_eq "catalog unavailable -> 503" "$code" "503"
  curl -fsS -X POST "$CATALOG_URL/api/debug/config?forcedStatus=0" >/dev/null
  curl -fsS -X POST "$ENROLLMENT_URL/api/resilience/reset" >/dev/null
}

print_usage() {
  cat <<EOF
Использование: bash test_all_lab5.sh <task|all>
  Задачи: 1-5 | 6 | 7 | 8-11 | 12 | 13-17 | all
EOF
}

[ $# -eq 0 ] && { print_usage; exit 0; }
: > "$REPORT_FILE"
echo "==== ПРОВЕРКА ЛР5 (ВАРИАНТ 1) — $(date) ====" | tee -a "$REPORT_FILE"
check_all; issue_tokens

for arg in "$@"; do
  case "$arg" in
    1-5|1|2|3|4|5) task_1_5 ;;
    6) task_6 ;;
    7) task_7 ;;
    8-11|8|9|10|11) task_8_11 ;;
    12) task_12 ;;
    13-17|13|14|15|16|17) task_13_17 ;;
    all) task_1_5; task_6; task_7; task_8_11; task_12; task_13_17 ;;
    *) print_usage; exit 1 ;;
  esac
done
echo "ИТОГ: passed=$PASSED, failed=$FAILED" | tee -a "$REPORT_FILE"
[ "$FAILED" -eq 0 ]
