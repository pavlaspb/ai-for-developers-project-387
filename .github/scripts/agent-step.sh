#!/usr/bin/env bash
set -euo pipefail

# Only a failed step sets a reason. Preserve the exit code and the original log.
stage=$1
shift
code=0
case "$stage" in
  model)
    if [[ -z ${OPENAI_API_KEY:-} ]]; then
      echo "reason=infra" >> "$GITHUB_OUTPUT"
      exit 1
    fi
    timeout --kill-after=30s 20m bash .github/scripts/run-opencode.sh || code=$?
    case "$code" in
      0) exit 0 ;;
      124|137) reason=timeout ;;
      125|126|127) reason=infra ;;
      *) reason=agent_failed ;;
    esac ;;
  check)
    log=$(mktemp "$RUNNER_TEMP/check.XXXXXX")
    trap 'rm -f "$log"' EXIT
    "$@" 2>&1 | tee "$log" || code=$?
    if [[ $code == 0 ]]; then exit 0; fi
    if [[ $code == 126 || $code == 127 ]]; then
      reason=infra
    else
      # Parallel mise output can interleave failed tests and download retries.
      # Strip colours only for matching, leaving the original log intact.
      reason=$(awk '
        { gsub(/\033\[[0-9;]*m/, "") }
        /Tests run: [0-9]+, Failures: [1-9]/ { failed = 1 }
        /Tests run: [0-9]+, Failures: [0-9]+, Errors: [1-9]/ { failed = 1 }
        /(Test Files|Tests)[[:space:]]+[1-9][0-9]*[[:space:]]+failed/ { failed = 1 }
        /(^|[[:space:]])FAIL[[:space:]]/ { failed = 1 }
        /wget: Failed to fetch https?:\/\/|Could not transfer artifact / { network = 1 }
        /npm (ERR!|error) code (EAI_AGAIN|ENOTFOUND|ECONNRESET|ETIMEDOUT)/ { network = 1 }
        /curl: \((6|7|28)\)/ { network = 1 }
        END { print (network && !failed) ? "infra" : "agent_failed" }
      ' "$log")
    fi ;;
  *) exit 2 ;;
esac
echo "reason=$reason" >> "$GITHUB_OUTPUT"
exit "$code"
