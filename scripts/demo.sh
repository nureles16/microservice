#!/usr/bin/env bash
# Runs the full flow through the gateway and checks every step. Stops with exit code 1 on the first problem.
# Needs only bash and curl. Usage: ./scripts/demo.sh   (or BASE_URL=http://localhost:8088 ./scripts/demo.sh)
set -euo pipefail
cd "$(dirname "$0")/.."

env_value() { sed -n "s/^$1=//p" .env 2>/dev/null | tr -d '\r'; }

GATEWAY_PORT="${GATEWAY_PORT:-$(env_value GATEWAY_PORT)}"
BASE_URL="${BASE_URL:-http://localhost:${GATEWAY_PORT:-8080}}"
ADMIN_EMAIL="${ADMIN_EMAIL:-$(env_value ADMIN_EMAIL)}"
ADMIN_PASSWORD="${ADMIN_PASSWORD:-$(env_value ADMIN_PASSWORD)}"
RUN_ID="$(date +%s)-$$"
STATUS=""
BODY=""

step() { printf '\n== %s\n' "$1"; }
ok() { printf '   ok: %s\n' "$1"; }
fail() { printf '   FAILED: %s\n   last response: %s %s\n' "$1" "$STATUS" "$BODY" >&2; exit 1; }

# call METHOD PATH TOKEN [JSON] -> sets STATUS and BODY
call() {
    local args=(-s -X "$1" "$BASE_URL$2" -H 'Content-Type: application/json' --max-time 15 -w '\n%{http_code}')
    [ -n "$3" ] && args+=(-H "Authorization: Bearer $3")
    [ $# -ge 4 ] && args+=(-d "$4")
    local response
    response="$(curl "${args[@]}")" || true
    STATUS="${response##*$'\n'}"
    BODY="${response%$'\n'*}"
}
expect() { [ "$STATUS" = "$1" ] || fail "$2 (expected HTTP $1)"; ok "$2"; }

# First string value of a JSON field in BODY
field() { grep -o "\"$1\":\"[^\"]*\"" <<<"$BODY" | head -n 1 | cut -d '"' -f 4; }
# Id of the question or option that has this text
id_of() { grep -o "{\"id\":\"[^\"]*\",\"text\":\"$1\"" <<<"$BODY" | head -n 1 | cut -d '"' -f 4; }

login() {
    call POST /api/auth/login "" "{\"email\":\"$1\",\"password\":\"$2\"}"
    [ "$STATUS" = 200 ] || fail "login of $1"
    TOKEN="$(field accessToken)"
}

# Another program could be using this port. Check before sending a password to it.
call GET /api/auth/me ""
[ "$STATUS" = 401 ] && grep -q 'A valid access token is required' <<<"$BODY" \
    || fail "$BASE_URL is not the exam-platform gateway. Is it running? Is GATEWAY_PORT right?"

step "1. Admin creates a teacher"
login "$ADMIN_EMAIL" "$ADMIN_PASSWORD"; ADMIN="$TOKEN"
TEACHER_EMAIL="teacher-$RUN_ID@demo.local"
call POST /api/auth/teachers "$ADMIN" "{\"email\":\"$TEACHER_EMAIL\",\"password\":\"demo-password\",\"fullName\":\"Demo Teacher\"}"
expect 201 "teacher created"
login "$TEACHER_EMAIL" demo-password; TEACHER="$TOKEN"

step "2. Student registers"
STUDENT_EMAIL="student-$RUN_ID@demo.local"
call POST /api/auth/register "" "{\"email\":\"$STUDENT_EMAIL\",\"password\":\"demo-password\",\"fullName\":\"Demo Student\",\"role\":\"ADMIN\"}"
expect 201 "student registered"
[ "$(field role)" = STUDENT ] || fail "a registration must create a STUDENT"
ok "asking for the ADMIN role was ignored"
login "$STUDENT_EMAIL" demo-password; STUDENT="$TOKEN"

step "3. Teacher creates and publishes an exam"
EXAM='{"title":"Capitals","description":"Demo exam","durationMinutes":10,"questions":[
 {"text":"Capital of France?","points":5,"options":[{"text":"Paris","correct":true},{"text":"Lyon","correct":false}]},
 {"text":"Capital of Japan?","points":5,"options":[{"text":"Osaka","correct":false},{"text":"Tokyo","correct":true}]}]}'
call POST /api/exams "" "$EXAM"; expect 401 "request without a token is rejected"
call POST /api/exams "$STUDENT" "$EXAM"; expect 403 "student cannot create an exam"
call POST /api/exams "$TEACHER" "$EXAM"; expect 201 "draft created"
EXAM_ID="$(field id)"
call POST "/api/exams/$EXAM_ID/publish" "$TEACHER"; expect 200 "exam published"
call PUT "/api/exams/$EXAM_ID" "$TEACHER" "$EXAM"; expect 409 "published exam cannot be edited"

step "4. Student takes the exam"
# The exam reaches attempt-service through Kafka, so it can take a moment (eventual consistency)
for _ in $(seq 1 30); do
    call POST /api/attempts "$STUDENT" "{\"examId\":\"$EXAM_ID\"}"
    [ "$STATUS" = 404 ] || break
    sleep 1
done
expect 201 "attempt started"
if grep -qi correct <<<"$BODY"; then fail "the student must not see correct answers"; fi
ok "questions contain no correct answers"
ATTEMPT_ID="$(field id)"
Q1="$(id_of 'Capital of France?')"; PARIS="$(id_of Paris)"
Q2="$(id_of 'Capital of Japan?')"; OSAKA="$(id_of Osaka)"
call POST /api/attempts "$STUDENT" "{\"examId\":\"$EXAM_ID\"}"; expect 409 "second attempt is rejected"
call PUT "/api/attempts/$ATTEMPT_ID/answers" "$STUDENT" "{\"questionId\":\"$Q1\",\"optionId\":\"$PARIS\"}"
expect 200 "right answer saved"
call PUT "/api/attempts/$ATTEMPT_ID/answers" "$STUDENT" "{\"questionId\":\"$Q2\",\"optionId\":\"$OSAKA\"}"
expect 200 "wrong answer saved"
call POST "/api/attempts/$ATTEMPT_ID/submit" "$STUDENT"; expect 200 "attempt submitted"

step "5. The result appears"
for _ in $(seq 1 30); do
    call GET "/api/results/attempts/$ATTEMPT_ID" "$STUDENT"
    [ "$STATUS" = 200 ] && [ "$(field status)" = GRADED ] && break
    sleep 1
done
expect 200 "student sees the result"
grep -q '"score":5,"maxScore":10' <<<"$BODY" || fail "expected 5 of 10 points"
ok "score is 5 of 10"
call GET "/api/results/exams/$EXAM_ID" "$TEACHER"; expect 200 "teacher sees the results of the exam"
grep -q "$ATTEMPT_ID" <<<"$BODY" || fail "the attempt must be in the teacher's list"
call GET "/api/results/exams/$EXAM_ID" "$STUDENT"; expect 403 "student cannot see the results of everyone"

printf '\nDemo finished: all steps passed.\n'
