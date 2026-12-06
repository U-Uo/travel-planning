#!/usr/bin/env bash
set -euo pipefail

project_root="$(cd "$(dirname "$0")/../.." && pwd)"
profiles_dir="$project_root/backend/target/context-memory-eval-profiles"
case "$profiles_dir" in
  "$project_root/backend/target/"*) ;;
  *) echo "拒绝清理工作区外的画像目录：$profiles_dir" >&2; exit 2 ;;
esac

cleanup() {
  rm -rf -- "$profiles_dir"
}
cleanup
trap cleanup EXIT

export MAVEN_OPTS="${MAVEN_OPTS:-} -Dfile.encoding=UTF-8 -Dstdout.encoding=UTF-8 -Dstderr.encoding=UTF-8"

if command -v mvn.cmd >/dev/null 2>&1; then
  maven_command="mvn.cmd"
  pom_file="$(cygpath -w "$project_root/backend/pom.xml")"
  local_repository="$(cygpath -w "$project_root/.m2/repository")"
  profiles_property="$(cygpath -w "$profiles_dir")"
else
  maven_command="mvn"
  pom_file="$project_root/backend/pom.xml"
  local_repository="$project_root/.m2/repository"
  profiles_property="$profiles_dir"
fi

"$maven_command" -f "$pom_file" -Dmaven.repo.local="$local_repository" \
  -Dlooptrip.context-memory-eval=true \
  -Dlooptrip.context-memory-eval.profiles="$profiles_property" \
  -Dtest=ContextMemoryEvaluationTests test
