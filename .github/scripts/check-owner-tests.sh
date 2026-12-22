#!/usr/bin/env bash
set -euo pipefail

# Run the staged owner tests against the original UI in a disposable directory.
test_file=frontend/src/OwnerPage.test.tsx
if git diff --cached --quiet -- "$test_file"; then exit 0; fi
mise run generate:sdk
base=$(mktemp -d)
trap 'rm -rf "$base"' EXIT
git archive HEAD frontend | tar -x -C "$base"
cp "$test_file" "$base/$test_file"
ln -s "$PWD/frontend/node_modules" "$base/frontend/node_modules"
ln -s "$PWD/frontend/.generated" "$base/frontend/.generated"
echo "OwnerPage tests on base $(git rev-parse HEAD)"
if mise exec -- npm --prefix "$base/frontend" test -- OwnerPage --reporter=verbose --reporter=json --outputFile.json="$base/result.json"; then
  echo "::error::The new tests did not detect missing behavior"
  exit 1
fi
# A broken toolchain or a suite import failure is not a failing test.
jq -e '.numFailedTests > 0 and any(.testResults[].assertionResults[]; .status == "failed")' "$base/result.json"
