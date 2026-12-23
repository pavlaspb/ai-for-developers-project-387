#!/usr/bin/env bash
set -euo pipefail

for file in .github/scripts/*.sh; do bash -n "$file"; done
bash .github/scripts/test-review.sh
bash .github/scripts/test-release-review.sh
bash .github/scripts/test-agent-step.sh
bash .github/scripts/test-audit.sh
RUNNER_TEMP=$(mktemp -d)
export RUNNER_TEMP
trap 'rm -rf "$RUNNER_TEMP"' EXIT
export GITHUB_REPOSITORY=example/calendar GITHUB_RUN_ID=20 GITHUB_RUN_ATTEMPT=1 NUMBER=7
export GITHUB_OUTPUT="$RUNNER_TEMP/output"
export GITHUB_SERVER_URL=https://github.com PR_BRANCH=example RESULT=failure
cat > "$RUNNER_TEMP/gh" <<'MOCK'
#!/usr/bin/env bash
case "$*" in
  'api --paginate '*) cat "$RUNNER_TEMP/history" ;;
  'api repos/example/calendar/pulls/7 '*) echo abc123 ;;
  'issue comment 7 --body '*) echo "$*" > "$RUNNER_TEMP/comment" ;;
  *) exit 1 ;;
esac
MOCK
chmod +x "$RUNNER_TEMP/gh"
export PATH="$RUNNER_TEMP:$PATH"
budget() {
  : > "$GITHUB_OUTPUT"
  bash .github/scripts/pr-budget.sh
}
cat > "$RUNNER_TEMP/history" <<'JSON'
{"id":18,"display_title":"OpenCode PR #70","run_attempt":5}
{"id":19,"display_title":"OpenCode discussion","run_attempt":3}
{"id":20,"display_title":"OpenCode PR #7","run_attempt":1}
JSON
budget
echo '{"id":21,"display_title":"OpenCode PR #7","run_attempt":1,"conclusion":"cancelled"}' >> "$RUNNER_TEMP/history"
GITHUB_RUN_ID=21 budget
sed 's/"id":20,.*$/"id":20,"display_title":"OpenCode PR #7","run_attempt":2}/' "$RUNNER_TEMP/history" > "$RUNNER_TEMP/next"
mv "$RUNNER_TEMP/next" "$RUNNER_TEMP/history"
export GITHUB_RUN_ATTEMPT=2
if budget; then echo "Rerun must exhaust budget"; exit 1; fi
grep -Fxq reason=limit_exhausted "$GITHUB_OUTPUT"
REASON=limit_exhausted bash .github/scripts/agent-result.sh
grep -Fq 'Нужен человек · limit_exhausted · SHA abc123 · [Логи](https://github.com/example/calendar/actions/runs/20/attempts/2)' "$RUNNER_TEMP/comment"
if GITHUB_RUN_ID=22 budget 2>/dev/null; then echo "Missing history must block access"; exit 1; fi
echo "Budget and handoff tests passed"
