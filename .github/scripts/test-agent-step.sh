#!/usr/bin/env bash
set -euo pipefail

export RUNNER_TEMP
RUNNER_TEMP=$(mktemp -d)
trap 'rm -rf "$RUNNER_TEMP"' EXIT
export PATH="$RUNNER_TEMP:$PATH" GITHUB_OUTPUT="$RUNNER_TEMP/output"
cat > "$RUNNER_TEMP/timeout" <<'MOCK'
#!/usr/bin/env bash
exit "$EXIT_CODE"
MOCK
chmod +x "$RUNNER_TEMP/timeout"

expect_step() {
  local expected=$1 code=$2 result=0
  shift 2
  : > "$GITHUB_OUTPUT"
  EXIT_CODE="$code" bash .github/scripts/agent-step.sh "$@" > "$RUNNER_TEMP/log" 2>&1 || result=$?
  if [[ "$result" != "$code" || "$(cat "$GITHUB_OUTPUT")" != "$expected" ]]; then
    echo "Expected $expected and exit $code for $1, got exit $result"
    cat "$GITHUB_OUTPUT" "$RUNNER_TEMP/log"
    exit 1
  fi
}

export OPENAI_API_KEY=''
expect_step reason=infra 1 model
export OPENAI_API_KEY=test-only
expect_step '' 0 model
expect_step reason=timeout 124 model
expect_step reason=timeout 137 model
expect_step reason=agent_failed 1 model
expect_step reason=infra 127 model
expect_step '' 0 check true
expect_step reason=agent_failed 1 check bash -c 'echo "Tests run: 1, Failures: 1"; exit 1'
expect_step reason=infra 1 check bash -c 'echo "[install:chromium] wget: Failed to fetch https://repo.maven.apache.org/maven2/apache-maven-3.10.2-bin.zip" >&2; exit 1'
grep -q "wget: Failed to fetch" "$RUNNER_TEMP/log"
expect_step reason=infra 2 check bash -c 'echo "npm error code EAI_AGAIN"; exit 2'
expect_step reason=agent_failed 7 check bash -c '
  printf "%s\n" "npm error code ECONNRESET" "Retry succeeded" "Tests run: 3, Failures: 1"
  exit 7
'
printf '%s\n' 'npm error code ECONNRESET' 'Retry succeeded' 'Tests run: 3, Failures: 1' |
  cmp - "$RUNNER_TEMP/log"
expect_step reason=agent_failed 1 check bash -c '
  echo "[test:backend] Tests run: 3, Failures: 0, Errors: 1"
  echo "[install:frontend] npm error code ECONNRESET"
  exit 1
'
expect_step reason=agent_failed 1 check bash -c '
  printf "[test:frontend] Test Files  \033[31m1 failed\033[0m | 2 passed (3)\n"
  echo "[install:chromium] wget: Failed to fetch https://repo.maven.apache.org/maven.zip"
  exit 1
'
expect_step reason=infra 2 check bash -c '
  echo "[test:frontend] Test Files  3 passed (3)"
  echo "[install:frontend] npm error code EAI_AGAIN"
  exit 2
'

# A successful retry must not mask a later failure in another check.
for failure in \
  '[build:frontend] src/main.ts(2,3): error TS2304: Cannot find name' \
  '[check:backend] [ERROR] COMPILATION ERROR :' \
  'Broken.java:1: error: incompatible types' \
  '[lint:frontend] src/main.ts:1:5: warning eslint(no-constant-condition): Unexpected constant condition' \
  'src/App.tsx:3:7: error eslint(no-undef): Undefined variable' \
  '[lint:frontend] Found 0 warnings and 1 error.' \
  '[lint:frontend] Found 1 warning and 0 errors.'; do
  expect_step reason=agent_failed 1 check bash -c '
    echo "[install:frontend] npm error code ECONNRESET"
    echo "$1"
    exit 1
  ' _ "$failure"
done
expect_step reason=agent_failed 1 check bash -c '
  echo "[install:frontend] npm error code ECONNRESET"
  echo "[install:frontend] Retry succeeded"
  echo "[check:openapi] Unexpected contract difference"
  exit 1
'
expect_step reason=agent_failed 1 check bash -c '
  echo "[build:frontend] error TS2304: Cannot find name"
  echo "[install:frontend] npm error code ECONNRESET"
  exit 1
'
expect_step reason=agent_failed 1 check bash -c '
  echo "[install:frontend] npm error code ECONNRESET"
  echo "[lint:frontend] ERROR task failed"
  echo "[check] ERROR task failed"
  exit 1
'
expect_step reason=infra 1 check bash -c '
  echo "[install:frontend] npm error code ECONNRESET"
  echo "[install:chromium] wget: Failed to fetch https://repo.maven.apache.org/maven.zip"
  echo "[install:frontend] Retry succeeded"
  echo "[lint:frontend] Found 0 warnings and 0 errors."
  echo "[install:chromium] ERROR task failed"
  echo "[check] ERROR task failed"
  exit 1
'

# Invalid model output must fail before Git or GitHub is called.
export GH_TOKEN=test-only PR_BRANCH='' NUMBER=14 GITHUB_RUN_ID=123 DEFAULT_BRANCH=main
for tool in git gh; do
  printf '#!/usr/bin/env bash\nexit 99\n' > "$RUNNER_TEMP/$tool"
  chmod +x "$RUNNER_TEMP/$tool"
done
for title in 'invalid title' 'ci(agent): missing sections (#14)'; do
  echo "$title" > "$RUNNER_TEMP/reply.md"
  : > "$GITHUB_OUTPUT"
  if bash .github/scripts/publish-changes.sh > "$RUNNER_TEMP/log"; then
    echo "Unexpectedly accepted invalid response"; exit 1
  fi
  grep -Fxq reason=agent_failed "$GITHUB_OUTPUT"
done
echo "Agent failure classification tests passed"
