#!/usr/bin/env bash
set -euo pipefail

# Runs from the base revision, before installation or access to the model key.
[[ "$GITHUB_ACTOR" == 'github-actions[bot]' ]] || exit 1
[[ "$GITHUB_TRIGGERING_ACTOR" == "$GITHUB_ACTOR" || "$GITHUB_TRIGGERING_ACTOR" == pavlaspb ]] || exit 1
base=$(jq -er --arg repo "$GITHUB_REPOSITORY" --arg sha "$HEAD_SHA" '
  .pull_request |
  select(.user.login == "github-actions[bot]" and .user.type == "Bot" and .user.id == 41898282
    and .head.repo.full_name == $repo and .head.ref == "release-please--branches--main"
    and .head.sha == $sha and .base.ref == "main" and .changed_files == 2) |
  .base.sha' "$GITHUB_EVENT_PATH")

# Compare the immutable event revisions, not the current tip of a moving branch.
gh api "repos/$GITHUB_REPOSITORY/compare/$base...$HEAD_SHA" | jq -e '
  (.files | map(.filename) | sort) == ["CHANGELOG.md","version.txt"] and
  all(.files[]; .status == "added" or .status == "modified")' >/dev/null
