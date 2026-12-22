#!/usr/bin/env bash
set -euo pipefail

# Only this step reads GitHub. Keep the model outside the checkout.
context="$RUNNER_TEMP/review"
mkdir -p "$context"
rm -f "$context/browser.txt"
bash .github/scripts/review-ci.sh
cp REVIEW.md AGENTS.md GLOSSARY.md "$context/"
gh pr view "$NUMBER" --json title,body,headRefOid,comments,reviews,statusCheckRollup > "$context/pr.json"
jq -e --arg sha "$HEAD_SHA" '.headRefOid == $sha' "$context/pr.json" >/dev/null
gh pr diff "$NUMBER" > "$context/pr.diff"
gh api --paginate "repos/$GITHUB_REPOSITORY/pulls/$NUMBER/comments" \
  --jq '.[] | {path,line,body,user:.user.login}' > "$context/lines.jsonl"
# GitHub's messageHeadline can move the ticket suffix into messageBody.
gh api --paginate "repos/$GITHUB_REPOSITORY/pulls/$NUMBER/commits" |
  jq -r '.[] | .sha + " " + (.commit.message | split("\n")[0])' > "$context/commits.txt"
grep -q "^$HEAD_SHA " "$context/commits.txt"

# Resolve only local issue numbers. Include comment URLs to identify the approval.
jq -r '.body | scan("(?:#|/issues/)([1-9][0-9]*)") | .[0]' "$context/pr.json" |
  sort -u | head -20 > "$context/references.txt"
while read -r issue; do
  gh issue view "$issue" --json number,title,body,labels,comments,url > "$context/issue-$issue.json" ||
    echo "Issue #$issue unavailable" > "$context/issue-$issue.json"
done < "$context/references.txt"
