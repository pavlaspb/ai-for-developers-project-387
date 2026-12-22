#!/usr/bin/env bash
set -euo pipefail

# The workflow sets this title only for commands from the owner on PRs.
# Include the current attempt. Never infer a free attempt from missing history.
limit=2
title="OpenCode PR #$NUMBER"
gh api --paginate "repos/$GITHUB_REPOSITORY/actions/workflows/opencode.yml/runs?per_page=100" \
  --jq '.workflow_runs[] | {id,display_title,run_attempt}' > "$RUNNER_TEMP/runs.jsonl"
used=$(jq -es --arg title "$title" --argjson id "$GITHUB_RUN_ID" --argjson attempt "$GITHUB_RUN_ATTEMPT" '
  map(select(.display_title == $title)) | unique_by(.id) |
  if any(.[]; .id == $id and .run_attempt == $attempt) and
     all(.[]; (.run_attempt | type) == "number" and .run_attempt >= 1)
  then map(.run_attempt) | add
  else error("Incomplete attempt history") end' "$RUNNER_TEMP/runs.jsonl")
echo "$title: $used attempts including this run, limit $limit"
if (( used > limit )); then
  echo "reason=limit_exhausted" >> "$GITHUB_OUTPUT"
  exit 1
fi
