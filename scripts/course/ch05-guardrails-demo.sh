#!/usr/bin/env bash
set -euo pipefail

project_root="$(cd "$(dirname "$0")/../.." && pwd)"
log_file="$(mktemp)"
trap 'rm -f "$log_file"' EXIT
export MAVEN_OPTS="${MAVEN_OPTS:-} -Dfile.encoding=UTF-8 -Dstdout.encoding=UTF-8 -Dstderr.encoding=UTF-8"

if command -v mvn.cmd >/dev/null 2>&1; then
  maven_command="mvn.cmd"
  pom_file="$(cygpath -w "$project_root/backend/pom.xml")"
  local_repository="$(cygpath -w "$project_root/.m2/repository")"
else
  maven_command="mvn"
  pom_file="$project_root/backend/pom.xml"
  local_repository="$project_root/.m2/repository"
fi

if ! "$maven_command" -q -f "$pom_file" -Dmaven.repo.local="$local_repository" \
  -Dtest=ChapterGuardrailDemoTest test >"$log_file" 2>&1; then
  cat "$log_file"
  exit 1
fi

grep -E '^===|^\[记账\]|^\[第 |^原因：|^证据：|^建议：' "$log_file" || true
