#!/usr/bin/env bash
set -euo pipefail

dir="$RUNNER_TEMP/home"
mkdir -p "$dir"

no_data() {
  echo '{"page":"/","check":"meta-description","result":"unavailable"}' > "$dir/report.json"
  echo 'Нет данных для аудита главной страницы. Исправление не подтверждено. Проверьте сборку и HTML в логах запуска.' >> "$GITHUB_STEP_SUMMARY"
  exit 1
}
trap no_data ERR

mise run build:frontend
cp frontend/dist/index.html "$dir/"
node frontend/audit.mjs > "$dir/report.json"
cat "$dir/report.json"
