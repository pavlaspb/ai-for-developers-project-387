#!/usr/bin/env bash
set -euo pipefail

: "${GH_TOKEN:?Missing AGENT_GITHUB_TOKEN}"
branch=${PR_BRANCH:-opencode/issue-$NUMBER-$GITHUB_RUN_ID}
[[ "$branch" != "$DEFAULT_BRANCH" ]]
reply="$RUNNER_TEMP/reply.md"
title=$(head -n 1 "$reply")
if [[ ! $title =~ ^[a-z]+(\([a-z0-9_-]+\))?!?:\ .+\ \(#[1-9][0-9]*\)$ ]]; then
  echo "::error::Expected Conventional Commits title ending with (#N)"
  echo "reason=agent_failed" >> "$GITHUB_OUTPUT"
  exit 1
fi
if [[ -z "$PR_BRANCH" ]]; then
  for section in Проверки Риск Откат; do
    if ! grep -q "^## $section" "$reply"; then
      echo "reason=agent_failed" >> "$GITHUB_OUTPUT"
      exit 1
    fi
  done
fi
git config user.name opencode-agent
git config user.email opencode-agent@users.noreply.github.com
git commit -m "$title"
git -c credential.helper= -c 'credential.helper=!gh auth git-credential' push origin "HEAD:refs/heads/$branch"
sha=$(git rev-parse HEAD)
run="$GITHUB_SERVER_URL/$GITHUB_REPOSITORY/actions/runs/$GITHUB_RUN_ID/attempts/$GITHUB_RUN_ATTEMPT"
printf '\n[Лог mise run check](%s) · SHA `%s`\n' "$run" "$sha" >> "$reply"
if [[ -z "$PR_BRANCH" ]]; then
  tail -n +2 "$reply" > "$RUNNER_TEMP/body.md"
  gh pr create --draft --base "$DEFAULT_BRANCH" --head "$branch" \
    --title "$title" --body-file "$RUNNER_TEMP/body.md" > "$reply"
fi
