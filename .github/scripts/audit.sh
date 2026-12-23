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
      | {number, title, state, closed_at, known: $known, context: $text[$start:$start+400]} ]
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
base="$GITHUB_SERVER_URL/$GITHUB_REPOSITORY"
last=$(gh api --paginate "$api/$journal/comments?per_page=100" |
  jq -sr '[.[][] | select(.user.login == "github-actions[bot]") | .body
    | select(startswith("<!-- calendar-audit:home:")) | split("\n")[0]] | last // ""')

# Prefer an open finding, then the most recent closed one. Include manual matches.
candidate=$(jq -r .issue "$reply")
if [[ $last =~ ^"<!-- calendar-audit:home:missing Задача по находке — #"([0-9]+)" -->"$ ||
      $last =~ ^"<!-- calendar-audit:home:ok fix="([0-9]+)/[0-9]+" -->"$ ]]; then
  previous=${BASH_REMATCH[1]}
else
  previous=0
fi
number=$(jq -r --argjson candidate "$candidate" --argjson previous "$previous" '
  map(select(.known or .number == $candidate or .number == $previous)) |
  max_by([.state == "open", .closed_at, .known, .number]).number // 0' "$issues")
pr=0
if jq -e --argjson n "$number" 'any(.[]; .number == $n and .state == "closed")' "$issues" >/dev/null; then
  pr=$(bash .github/scripts/audit-fix.sh "$number")
fi

# GitHub has no atomic compare-and-write across Git refs and Issues.
check_main() {
  local tip
  tip=$(gh api "repos/$GITHUB_REPOSITORY/git/ref/heads/main" --jq .object.sha)
  if [[ $tip != "$GITHUB_SHA" ]]; then
    echo "::error::Stale audit. Run again on the current main."
    exit 1
  fi
}

finding=''
state="<!-- calendar-audit:home:ok  -->"
if [[ $pr != 0 ]]; then
  proof="<!-- calendar-audit:home:ok fix=$number/$pr -->"
  links="[Задача #$number]($base/issues/$number) · [Исправляющий PR #$pr]($base/pull/$pr)"
  if [[ $result == ok ]]; then
    state=$proof
    finding="Исправление подтверждено проверкой сборки. $links"
  elif [[ $last == "$proof" ]]; then
    title="Повторное появление проблемы — нет описания главной страницы после PR #$pr"
    details="$details

Повторное появление после успешной проверки исправления. $links"
    number=0
  fi
fi
if [[ $result == missing ]]; then
  if [[ $number == 0 ]]; then
    check_main
    url=$(gh issue create --label needs-triage --title "$title" --body "$marker
$details

Предложение для разбора — добавить непустой meta description в head и повторить аудит сборки.")
    number=${url##*/}
    [[ $number =~ ^[0-9]+$ ]]
  fi
  finding="Задача по находке — #$number"
  state="<!-- calendar-audit:home:missing $finding -->"
fi

printf '%s\n\n%s\n' "$details" "$finding" >> "$GITHUB_STEP_SUMMARY"
if [[ $last == "$state" ]]; then
  echo "Результат не изменился. Повторная публикация пропущена." >> "$GITHUB_STEP_SUMMARY"
else
  check_main
  gh issue comment "$journal" --body "$state
$details

$finding"
fi
