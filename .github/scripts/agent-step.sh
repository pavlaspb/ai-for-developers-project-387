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
      reason=$(awk -f .github/scripts/check-failure.awk "$log")
    fi ;;
  *) exit 2 ;;
esac
echo "reason=$reason" >> "$GITHUB_OUTPUT"
exit "$code"
