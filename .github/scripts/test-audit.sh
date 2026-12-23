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
  'issue create --label needs-triage --title '*)
    echo create >> "$RUNNER_TEMP/writes"
    jq -n --arg body "$8" '[{number:24,title:"Edited",body:$body,user:{login:"github-actions[bot]"}}]' > "$RUNNER_TEMP/issues"
    echo https://github.com/example/calendar/issues/24 ;;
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
