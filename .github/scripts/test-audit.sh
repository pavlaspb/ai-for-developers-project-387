#!/usr/bin/env bash
set -euo pipefail

export RUNNER_TEMP
RUNNER_TEMP=$(mktemp -d)
trap 'rm -rf "$RUNNER_TEMP"' EXIT
export PATH="$RUNNER_TEMP:$PATH" GITHUB_REPOSITORY=example/calendar GITHUB_SHA=abc
export GITHUB_SERVER_URL=https://github.com GITHUB_RUN_ID=80 GITHUB_RUN_ATTEMPT=1
export REPORT_URL=https://example.org/report GITHUB_STEP_SUMMARY="$RUNNER_TEMP/summary"
mkdir "$RUNNER_TEMP/home"
cat > "$RUNNER_TEMP/gh" <<'MOCK'
#!/usr/bin/env bash
set -eu
case "$*" in
  'api --paginate repos/example/calendar/issues?'*) cat "$RUNNER_TEMP/issues" ;;
  'api --paginate repos/example/calendar/issues/19/comments?'*) cat "$RUNNER_TEMP/comments" ;;
  'api repos/example/calendar/git/ref/heads/main '*)
    if [[ -n ${MOVE_AFTER_CREATE:-} && -f "$RUNNER_TEMP/created" ]]; then
      echo newer
    else
      echo "${TIP:-abc}"
    fi ;;
  'api graphql '*)
    if [[ "$*" == *'number=22'* ]]; then
      echo manual >> "$RUNNER_TEMP/lookups"
    else
      [[ "$*" == *'number=24'* ]] || exit 1
    fi
    jq -n --arg target "${TARGET:-main}" '{data:{repository:{issue:{stateReason:"COMPLETED",
      timelineItems:{nodes:[{closer:{__typename:"PullRequest",number:25,mergedAt:"2026-01-01",
      repository:{nameWithOwner:"example/calendar"},baseRefName:$target}}]}}}}}' ;;
  'issue create --label needs-triage --title '*)
    touch "$RUNNER_TEMP/created"
    echo create >> "$RUNNER_TEMP/writes"
    number=${NEXT:-24}
    jq --argjson number "$number" --arg body "$8" '. + [{number:$number,title:"Edited",state:"open",
      body:$body,user:{login:"github-actions[bot]"}}]' "$RUNNER_TEMP/issues" > "$RUNNER_TEMP/new"
    mv "$RUNNER_TEMP/new" "$RUNNER_TEMP/issues"
    echo "https://github.com/example/calendar/issues/$number" ;;
  'issue comment 19 --body '*)
    echo comment >> "$RUNNER_TEMP/writes"
    jq -n --arg body "$5" '[{user:{login:"github-actions[bot]"},body:$body}]' > "$RUNNER_TEMP/comments" ;;
  *) exit 1 ;;
esac
MOCK
chmod +x "$RUNNER_TEMP/gh"
echo '[]' > "$RUNNER_TEMP/comments"
echo '[{"number":19},{"number":20,"pull_request":{}}]' > "$RUNNER_TEMP/issues"
audit() {
  echo "{\"result\":\"$1\"}" > "$RUNNER_TEMP/home/report.json"
  echo "{\"result\":\"$2\",\"issue\":$3,\"summary\":\"Проверка HTML\"}" > "$RUNNER_TEMP/reply.md"
  bash .github/scripts/audit.sh read
  bash .github/scripts/audit.sh publish
}

echo '[{"number":30,"title":"Поиск встречи"}]' > "$RUNNER_TEMP/issues"
if audit missing missing 30 > "$RUNNER_TEMP/invalid"; then
  echo "Unrelated issue accepted"
  exit 1
fi
echo '[{"number":30,"title":"Поиск встречи"},{"number":31,"title":"Главная без meta description"},{"number":32,"title":"На главной странице отсутствует description"},{"number":33,"title":"SEO","body":"На странице / отсутствует meta description"}]' > "$RUNNER_TEMP/issues"
bash .github/scripts/audit.sh read
jq -e 'map(.number) == [31,32,33] and (last.context | contains("На странице /"))' "$RUNNER_TEMP/audit-issues.json" >/dev/null
echo '[]' > "$RUNNER_TEMP/issues"
audit missing missing 0
grep -q 'Запуск' "$RUNNER_TEMP/issues"
grep -q '#24' "$RUNNER_TEMP/comments"
audit missing missing 0
grep -q 'Повторная публикация пропущена' "$GITHUB_STEP_SUMMARY"
audit missing missing 24
if audit missing ok 0 > "$RUNNER_TEMP/invalid"; then exit 1; fi
if audit missing missing 99 > "$RUNNER_TEMP/invalid"; then exit 1; fi
audit ok ok 0
audit ok ok 0
[[ $(cat "$RUNNER_TEMP/writes") == $'create\ncomment\ncomment' ]]
echo "Audit publication tests passed"

# A closed issue alone does not prove recovery, even if a PR closed it.
jq '.[0].state = "closed"' "$RUNNER_TEMP/issues" > "$RUNNER_TEMP/new"
mv "$RUNNER_TEMP/new" "$RUNNER_TEMP/issues"
audit missing missing 24
[[ $(grep -c create "$RUNNER_TEMP/writes") == 1 ]]
TARGET=feature audit ok ok 0
audit missing missing 24
[[ $(grep -c create "$RUNNER_TEMP/writes") == 1 ]]

# Recheck on main after the fix, skip a failed collection, then observe a regression.
audit ok ok 0
cp "$RUNNER_TEMP/comments" "$RUNNER_TEMP/confirmed"
# A failed build produces a separate artifact and does not invalidate the last good result.
printf '#!/usr/bin/env bash\nexit 1\n' > "$RUNNER_TEMP/mise"
chmod +x "$RUNNER_TEMP/mise"
if bash .github/scripts/collect-audit.sh; then
  echo "Missing data accepted"
  exit 1
fi
jq -e '.result == "unavailable"' "$RUNNER_TEMP/home/report.json" >/dev/null
grep -q 'Нет данных' "$GITHUB_STEP_SUMMARY"
if audit unavailable ok 0 > "$RUNNER_TEMP/invalid"; then exit 1; fi
if TIP=newer audit missing missing 24 > "$RUNNER_TEMP/invalid"; then
  echo "Stale audit accepted"
  exit 1
fi
cmp "$RUNNER_TEMP/confirmed" "$RUNNER_TEMP/comments"
NEXT=26 audit missing missing 24
jq -e 'length == 2 and last.state == "open" and
  (last.body | contains("/issues/24") and contains("/pull/25") and contains("Повторное"))' \
  "$RUNNER_TEMP/issues" >/dev/null
grep -q '#26' "$RUNNER_TEMP/comments"
cp "$RUNNER_TEMP/writes" "$RUNNER_TEMP/before"
NEXT=27 audit missing missing 24
NEXT=27 audit missing missing 0
cmp "$RUNNER_TEMP/before" "$RUNNER_TEMP/writes"
echo "Regression linked to issue #24 and PR #25 once, repeat skipped (fixtures)"

# A previous manual match closed later than the bot issue, despite its lower number.
jq '.[0].closed_at = "2026-01-01" | .[0:1] + [{number:22,title:"SEO description",state:"closed",
  closed_at:"2026-01-02"}]' "$RUNNER_TEMP/issues" > "$RUNNER_TEMP/new"
mv "$RUNNER_TEMP/new" "$RUNNER_TEMP/issues"
audit missing missing 22
audit ok ok 0
grep -q 'fix=22/25' "$RUNNER_TEMP/comments" || { echo "Wrong closed issue"; exit 1; }

# If the branch advances after issue creation, skip the stale journal entry.
mv "$RUNNER_TEMP/created" "$RUNNER_TEMP/earlier"
cp "$RUNNER_TEMP/comments" "$RUNNER_TEMP/confirmed"
if MOVE_AFTER_CREATE=1 NEXT=28 audit missing missing 22 > "$RUNNER_TEMP/invalid"; then
  echo "Stale journal update accepted"
  exit 1
fi
cmp "$RUNNER_TEMP/confirmed" "$RUNNER_TEMP/comments"
NEXT=29 audit missing missing 22
grep -q '#28' "$RUNNER_TEMP/comments"
[[ $(jq length "$RUNNER_TEMP/issues") == 3 ]]
echo "Latest fix selected and partial publication recovered without duplicates"

# A squash commit can be the closer instead of the PR itself (observed on issue 21).
cat > "$RUNNER_TEMP/gh" <<'MOCK'
#!/usr/bin/env bash
set -eu
[[ "$1 $2" == "api graphql" ]]
jq -n --arg sha "${MERGE_SHA:-abc}" --arg repo "${REPO:-example/calendar}" '
  {data:{repository:{issue:{stateReason:"COMPLETED",timelineItems:{nodes:[{closer:{
    __typename:"Commit",oid:"abc",associatedPullRequests:{nodes:[
      {number:44,mergedAt:"2026-01-02",repository:{nameWithOwner:$repo},baseRefName:"main",mergeCommit:{oid:"other"}},
      {number:45,mergedAt:"2026-01-02",repository:{nameWithOwner:$repo},baseRefName:"main",mergeCommit:{oid:$sha}}
    ]}
  }}]}}}}}'
MOCK
[[ $(bash .github/scripts/audit-fix.sh 41) == 45 ]] || { echo "Missing squash link"; exit 1; }
[[ $(MERGE_SHA=other bash .github/scripts/audit-fix.sh 41) == 0 ]]
[[ $(REPO=other/calendar bash .github/scripts/audit-fix.sh 41) == 0 ]]
echo "Squash closer verified against exact merge commit and repository"
