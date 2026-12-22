#!/usr/bin/env bash
set -euo pipefail

tmp=$(mktemp -d)
trap 'rm -rf "$tmp"' EXIT
export PATH="$tmp:$PATH" GITHUB_EVENT_PATH="$tmp/event.json"
export GITHUB_REPOSITORY=pavlaspb/ai-for-developers-project-387
export GITHUB_ACTOR='github-actions[bot]' GITHUB_TRIGGERING_ACTOR=pavlaspb
export HEAD_SHA=def
cat > "$tmp/gh" <<'MOCK'
#!/usr/bin/env bash
set -eu
[[ "$*" == "api repos/$GITHUB_REPOSITORY/compare/abc...def" ]] || exit 1
cat "$GITHUB_EVENT_PATH.files"
MOCK
chmod +x "$tmp/gh"
cat > "$tmp/pr" <<'JSON'
{
  "user":{"login":"github-actions[bot]","type":"Bot","id":41898282},
  "head":{"ref":"release-please--branches--main","sha":"def","repo":{"full_name":"pavlaspb/ai-for-developers-project-387"}},
  "base":{"ref":"main","sha":"abc"},
  "changed_files":2
}
JSON
cat > "$tmp/files" <<'JSON'
{"files":[{"filename":"version.txt","status":"modified"},{"filename":"CHANGELOG.md","status":"added"}]}
JSON

verify() {
  jq "{pull_request: ($1)}" "$tmp/pr" > "$GITHUB_EVENT_PATH"
  jq "$2" "$tmp/files" > "$GITHUB_EVENT_PATH.files"
  GITHUB_ACTOR="${3:-$GITHUB_ACTOR}" GITHUB_TRIGGERING_ACTOR="${4:-pavlaspb}" bash .github/scripts/verify-release.sh
}
reject() {
  if verify "$@" >/dev/null 2>&1; then
    echo "Unexpectedly allowed release review: $1 / $2"; exit 1
  fi
}
verify . .
verify . '.files[1].status="modified"' "$GITHUB_ACTOR" "$GITHUB_ACTOR"
reject . . "$GITHUB_ACTOR" other
reject . . other
for change in '.user.id=1' '.user.login="other[bot]"' '.head.repo.full_name="fork/calendar"' \
  '.head.ref="other"' '.base.ref="develop"' '.head.sha="old"' '.changed_files=3'; do
  reject "$change" .
done
reject . '.files[1].filename=".github/workflows/ci.yml"'
reject . '.files[0].status="renamed"'
reject . '.files[0].status="removed"'
reject . '.files=[]'
echo "Release review access tests passed"
