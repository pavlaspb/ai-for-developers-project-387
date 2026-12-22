#!/usr/bin/env bash
set -euo pipefail

# Only this step reads GitHub. Keep the model outside the checkout.
context="$RUNNER_TEMP/review"
mkdir -p "$context"
cp REVIEW.md AGENTS.md GLOSSARY.md "$context/"
gh pr view "$NUMBER" --json title,body,headRefOid,comments,reviews,commits,statusCheckRollup > "$context/pr.json"
jq -e --arg sha "$HEAD_SHA" '.headRefOid == $sha' "$context/pr.json" >/dev/null
gh pr diff "$NUMBER" > "$context/pr.diff"
gh api --paginate "repos/$GITHUB_REPOSITORY/pulls/$NUMBER/comments" \
  --jq '.[] | {path,line,body,user:.user.login}' > "$context/lines.jsonl"
gh api "repos/$GITHUB_REPOSITORY/actions/runs?head_sha=$HEAD_SHA" \
  --jq '.workflow_runs[] | {name,head_sha,status,conclusion,html_url,artifacts_url}' > "$context/runs.jsonl"

# Resolve only local issue numbers. Include comment URLs to identify the approval.
jq -r '.body | scan("(?:#|/issues/)([1-9][0-9]*)") | .[0]' "$context/pr.json" |
  sort -u | head -20 > "$context/references.txt"
while read -r issue; do
  gh issue view "$issue" --json number,title,body,labels,comments,url > "$context/issue-$issue.json" ||
    echo "Issue #$issue unavailable" > "$context/issue-$issue.json"
done < "$context/references.txt"
