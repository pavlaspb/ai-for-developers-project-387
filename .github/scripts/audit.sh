#!/usr/bin/env bash
set -euo pipefail

journal=19
marker='<!-- calendar-audit:home:meta-description -->'
title='Добавить описание главной страницы календаря в исходный HTML'
issues="$RUNNER_TEMP/audit-issues.json"
api="repos/$GITHUB_REPOSITORY/issues"

# Use the issues API instead of relying on the search index after creation.
gh api --paginate "$api?state=all&per_page=100" |
  jq -sc --argjson journal "$journal" --arg marker "$marker" --arg title "$title" '
    [ .[][] | select(.pull_request == null and .number != $journal)
      | (.title + " " + (.body // "")) as $text
      | (.title == $title or
         (.user.login == "github-actions[bot]" and ((.body // "") | contains($marker)))) as $known
      | ([$text | match("description|описани"; "i")][0]) as $match
      | select($known or $match != null)
      | ([0, (($match.offset // 0) - 160)] | max) as $start
      | {number, title, known: $known, context: $text[$start:$start+400]} ]
  ' > "$issues.current"

if [[ $1 == read ]]; then
  mv "$issues.current" "$issues"
  exit 0
fi
[[ $1 == publish ]]
if ! cmp -s "$issues" "$issues.current"; then
  echo "::error::Issues changed during audit. Run again with current data."
  exit 1
fi

report="$RUNNER_TEMP/home/report.json"
reply="$RUNNER_TEMP/reply.md"
jq -es --slurpfile report "$report" --slurpfile issues "$issues" '
  length == 1 and (.[0] |
    .result == $report[0].result and
    (.summary | type == "string" and length <= 800 and test("\\S") and
      (test("[@<>\\r\\n]|https?://") | not)) and
    (.issue as $n | $n == 0 or any($issues[0][]; .number == $n)) and
    (.result == "missing" or (.result == "ok" and .issue == 0)))
' "$reply" >/dev/null || { echo "::error::Invalid audit decision"; exit 1; }

result=$(jq -r .result "$reply")
summary=$(jq -r .summary "$reply")
run="$GITHUB_SERVER_URL/$GITHUB_REPOSITORY/actions/runs/$GITHUB_RUN_ID/attempts/$GITHUB_RUN_ATTEMPT"
details="Календарь звонков · главная страница / · HTML до выполнения JavaScript
Сборка $GITHUB_SHA · [Запуск]($run) · [HTML и report.json]($REPORT_URL)

OpenCode · $summary"
finding=''
if [[ $result == missing ]]; then
  number=$(jq -r 'first(.[] | select(.known) | .number) // 0' "$issues")
  if [[ $number == 0 ]]; then number=$(jq -r .issue "$reply"); fi
  if [[ $number == 0 ]]; then
    url=$(gh issue create --label needs-triage --title "$title" --body "$marker
$details

Предложение для разбора — добавить непустой meta description в head и повторить аудит сборки.")
    number=${url##*/}
    [[ $number =~ ^[0-9]+$ ]]
  fi
  finding="Задача по находке — #$number"
fi

# Compare only the last recorded state. A recovery after a failure is new information.
state="<!-- calendar-audit:home:$result $finding -->"
last=$(gh api --paginate "$api/$journal/comments?per_page=100" |
  jq -sr '[.[][] | select(.user.login == "github-actions[bot]") | .body
    | select(startswith("<!-- calendar-audit:home:")) | split("\n")[0]] | last // ""')
printf '%s\n\n%s\n' "$details" "$finding" >> "$GITHUB_STEP_SUMMARY"
if [[ $last == "$state" ]]; then
  echo "Результат не изменился. Повторная публикация пропущена." >> "$GITHUB_STEP_SUMMARY"
else
  gh issue comment "$journal" --body "$state
$details

$finding"
fi
