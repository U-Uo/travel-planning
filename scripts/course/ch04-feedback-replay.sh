#!/usr/bin/env bash
set -euo pipefail

scenario="${1:-}"
case "$scenario" in
  success) method="success" ;;
  feedback) method="feedback" ;;
  no-feedback) method="noFeedback" ;;
  max-rounds) method="maxRounds" ;;
  *)
    echo "用法: $0 success|feedback|no-feedback|max-rounds" >&2
    exit 2
    ;;
esac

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

if ! "$maven_command" -q -f "$pom_file" -Dmaven.repo.local="$local_repository" -Dtest="Chapter4FeedbackReplayTest#$method" test >"$log_file" 2>&1; then
  cat "$log_file"
  exit 1
fi

grep -E '场景=|第[0-9]+轮 (GENERATION_COMPLETED|REVIEW_COMPLETED|FEEDBACK_PREPARED|PLANNING_FINISHED)|第 2 轮收到上一轮反馈' "$log_file" || true
