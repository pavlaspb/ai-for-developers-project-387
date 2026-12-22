#!/usr/bin/env bash
set -euo pipefail

export RUNNER_TEMP
RUNNER_TEMP=$(mktemp -d)
trap 'rm -rf "$RUNNER_TEMP"' EXIT
export PATH="$RUNNER_TEMP:$PATH" GITHUB_REPOSITORY=example/calendar NUMBER=15 HEAD_SHA=abc
export GITHUB_SERVER_URL=https://github.com GITHUB_RUN_ID=77
cat > "$RUNNER_TEMP/gh" <<'MOCK'
#!/usr/bin/env bash
set -eu
case "$*" in
  'api repos/example/calendar/actions/workflows/ci.yml/runs?event=pull_request&head_sha=abc')
    status=completed
    if [[ ! -e "$RUNNER_TEMP/polled" ]]; then
      status=in_progress
      touch "$RUNNER_TEMP/polled"
    fi
    echo "{\"workflow_runs\":[
      {\"id\":45,\"pull_requests\":[{\"number\":16}],\"status\":\"completed\"},
      {\"id\":42,\"pull_requests\":[{\"number\":15}],\"status\":\"$status\",\"conclusion\":\"${OUTCOME:-success}\",\"run_attempt\":2,\"head_sha\":\"abc\",\"event\":\"pull_request\"}]}" ;;
  'run download 42 --name owner-bookings-abc-2 --dir '*)
    [[ -e "$RUNNER_TEMP/waited" ]]
    mkdir -p "$7"
    echo "${REVISION:-abc}" > "$7/revision.txt"
    echo 'mise run check passed · https://github.com/example/calendar/actions/runs/42' > "$7/result.txt"
    echo 'Tests run: 1, Failures: 0, Errors: 0, Skipped: 0' > "$7/io.github.pavlaspb.calendar.OwnerBookingsBrowserIT.txt"
    (cd "$RUNNER_TEMP" && zip -q "$7/owner-bookings-trace.zip" trace.trace) ;;
  'pr view '*)
    echo '{"headRefOid":"abc","body":"","commits":[{"messageHeadline":"ci(actions): ограничить вызовы по комментариям и сохранить описание P…"}]}' ;;
  'api repos/example/calendar/actions/runs?head_sha=abc '*) echo '{"status":"in_progress"}' ;;
  'pr diff '*|'api --paginate repos/example/calendar/pulls/15/comments '*) : ;;
  'api --paginate repos/example/calendar/pulls/15/commits')
    echo '[{"sha":"abc","commit":{"message":"ci(actions): ограничить вызовы по комментариям и сохранить описание PR (#14)\n\nТело"}}]' ;;
  *) echo "Unexpected gh command: $*" >&2; exit 1 ;;
esac
MOCK
printf '#!/usr/bin/env bash\ntouch "$RUNNER_TEMP/waited"\n' > "$RUNNER_TEMP/sleep"
chmod +x "$RUNNER_TEMP/gh" "$RUNNER_TEMP/sleep"
cat > "$RUNNER_TEMP/trace.trace" <<'JSON'
{"type":"before","method":"expect","callId":"1","params":{"selector":"Подробнее","expression":"to.be.visible"}}
{"type":"after","callId":"1","error":null}
JSON
context="$RUNNER_TEMP/review"
bash .github/scripts/review-context.sh
if [[ ! -f "$RUNNER_TEMP/waited" ]]; then
  echo "Reviewed before CI finished"; exit 1
fi
grep -q 'описание PR (#14)$' "$context/commits.txt"
grep -q 'Подробнее' "$context/browser.txt"
grep -q 'Tests run: 1' "$context/browser.txt"
if REVISION=old bash .github/scripts/review-context.sh > "$RUNNER_TEMP/stale.log" 2>&1; then
  echo 'Expected rejection of stale evidence'; exit 1
fi
grep -q 'Browser artifact SHA differs' "$RUNNER_TEMP/stale.log"
OUTCOME=failure bash .github/scripts/review-context.sh
grep -q failure "$context/ci.json"
test ! -e "$context/browser.txt"
echo "Review context tests passed"
