#!/usr/bin/env bash
set -euo pipefail

context="$RUNNER_TEMP/review"
runs="repos/$GITHUB_REPOSITORY/actions/workflows/ci.yml/runs?event=pull_request&head_sha=$HEAD_SHA"
# Only the latest PR run can supply evidence. A successful push check has no trace.
deadline=$((SECONDS + 900))
while true; do
  gh api "$runs" | jq --argjson pr "$NUMBER" --arg sha "$HEAD_SHA" '
    [.workflow_runs[] | select(.event == "pull_request" and .head_sha == $sha and
      any(.pull_requests[]; .number == $pr))] | max_by(.id) |
    {id, run_attempt, head_sha, status, conclusion, html_url}' > "$context/ci.json"
  if jq -e '.status == "completed"' "$context/ci.json" >/dev/null; then break; fi
  if (( SECONDS >= deadline )); then
    echo "::error::No completed PR check for #$NUMBER at $HEAD_SHA"
    exit 1
  fi
  sleep 10
done
cat "$context/ci.json"
# Failed checks are part of the review, but have no successful browser evidence.
if ! jq -e '.conclusion == "success"' "$context/ci.json" >/dev/null; then exit 0; fi

run=$(jq -er '.id' "$context/ci.json")
attempt=$(jq -er '.run_attempt' "$context/ci.json")
evidence=$(mktemp -d)
trap 'rm -rf "$evidence"' EXIT
gh run download "$run" --name "owner-bookings-$HEAD_SHA-$attempt" --dir "$evidence"
if [[ $(cat "$evidence/revision.txt") != "$HEAD_SHA" ]]; then
  echo "::error::Browser artifact SHA differs from PR head"
  exit 1
fi
grep -Fxq "mise run check passed · $GITHUB_SERVER_URL/$GITHUB_REPOSITORY/actions/runs/$run" "$evidence/result.txt"
report="$evidence/io.github.pavlaspb.calendar.OwnerBookingsBrowserIT.txt"
grep -Eq 'Tests run: [1-9][0-9]*, Failures: 0, Errors: 0, Skipped: 0(,|$)' "$report"
cat "$evidence/revision.txt" "$evidence/result.txt" "$report" > "$context/browser.txt"
# Pair each action with its outcome. Exclude binary resources and network traffic.
unzip -p "$evidence/owner-bookings-trace.zip" trace.trace | jq -ces '
  (map(select(.type == "after") | {key:.callId, value:.error}) | from_entries) as $errors |
  map(select(.type == "before" and .params.selector != null)) |
  if any(.[]; .method == "expect") then
    .[] | .callId as $id |
    {method, params:(.params | {selector,value,expression,isNot,expectedText,expectedNumber}
      | with_entries(select(.value != null))),
     outcome:(if ($errors | has($id)) then ($errors[$id] // "ok") else "incomplete" end)}
  else error("No assertions in Playwright trace") end' >> "$context/browser.txt"
echo "Verified browser evidence for $HEAD_SHA from run $run attempt $attempt"
