#!/usr/bin/env bash
set -euo pipefail

# A mention, an unmerged PR or a manual closure is not a verified fix.
gh api graphql -F owner='{owner}' -F name='{repo}' -F number="$1" -f query='
  query($owner:String!, $name:String!, $number:Int!) {
    repository(owner:$owner, name:$name) {
      issue(number:$number) {
        stateReason
        timelineItems(last:1, itemTypes:[CLOSED_EVENT]) {
          nodes { ... on ClosedEvent {
            closer { __typename ... on PullRequest {
              number mergedAt baseRefName repository { nameWithOwner }
            } }
          } }
        }
      }
    }
  }' | jq -er --arg repo "$GITHUB_REPOSITORY" '
    .data.repository.issue | if . == null then error("Issue unavailable") else . end |
    .timelineItems.nodes[0].closer as $pr |
    if .stateReason == "COMPLETED" and $pr.__typename == "PullRequest"
       and $pr.repository.nameWithOwner == $repo and $pr.baseRefName == "main" and $pr.mergedAt
    then $pr.number else 0 end'
