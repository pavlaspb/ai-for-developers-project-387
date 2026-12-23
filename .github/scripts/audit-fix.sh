#!/usr/bin/env bash
set -euo pipefail

# Closing keywords in a squash message can make the commit itself the closer.
gh api graphql -F owner='{owner}' -F name='{repo}' -F number="$1" -f query='
  fragment Fix on PullRequest {
    number mergedAt baseRefName repository { nameWithOwner } mergeCommit { oid }
  }
  query($owner:String!, $name:String!, $number:Int!) {
    repository(owner:$owner, name:$name) {
      issue(number:$number) {
        stateReason
        timelineItems(last:1, itemTypes:[CLOSED_EVENT]) {
          nodes { ... on ClosedEvent {
            closer {
              __typename
              ... on PullRequest { ...Fix }
              ... on Commit { oid associatedPullRequests(first:100) { nodes { ...Fix } } }
            }
          } }
        }
      }
    }
  }' | jq -er --arg repo "$GITHUB_REPOSITORY" '
    .data.repository.issue | if . == null then error("Issue unavailable") else . end |
    if .stateReason != "COMPLETED" then 0 else
      .timelineItems.nodes[0].closer as $closer |
      [ (if $closer.__typename == "PullRequest" then $closer
         elif $closer.__typename == "Commit" then
           $closer.associatedPullRequests.nodes[] | select(.mergeCommit.oid == $closer.oid)
         else empty end)
        | select(.repository.nameWithOwner == $repo and .baseRefName == "main" and .mergedAt)
        | .number ]
      | if length == 1 then first else 0 end
    end'
