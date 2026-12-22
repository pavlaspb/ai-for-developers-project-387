#!/usr/bin/env bash
set -euo pipefail

if [[ "$RESULT" == success ]]; then
  gh issue comment "$NUMBER" --body-file "$RUNNER_TEMP/reply.md"
  exit 0
fi
if [[ -n "$PR_BRANCH" ]]; then
  sha=$(gh api "repos/$GITHUB_REPOSITORY/pulls/$NUMBER" --jq .head.sha)
else
  sha=$GITHUB_SHA
fi
url="$GITHUB_SERVER_URL/$GITHUB_REPOSITORY/actions/runs/$GITHUB_RUN_ID/attempts/$GITHUB_RUN_ATTEMPT"
reason=${REASON:-infra}
gh issue comment "$NUMBER" --body "Нужен человек · $reason · SHA $sha · [Логи]($url)"
