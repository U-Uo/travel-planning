#!/usr/bin/env bash
set -euo pipefail

group="${1:-all}"
case "$group" in
  events) tests="SsePlanningEventSinkTests,PlanningEventSanitizerTests,CompositePlanningEventSinkTests" ;;
  cancel) tests="PlanningSessionInteractionTests#runningCancellationFinishesCurrentRoundAndKeepsBestVersion+cancel*" ;;
  revision) tests="PlanningIntentConfirmationTests#budgetRevisionWaitsForConfirmationAndDoesNotRecognizeTwice,Chapter7SessionReplayTest#revisionUsesFewerEstimatedTokensThanReplanningTwoVersionsFromScratch" ;;
  policy) tests="RevisionPolicyTests" ;;
  isolation) tests="PlanningIntentChatControllerTests" ;;
  rollback) tests="PlanningIntentConfirmationTests#rollbackExecutesDirectlyAndNeverCallsEngine,PlanningSessionInteractionTests#rejectedRevisionAndRollbackNeverCallEngine" ;;
  intent) tests="PlanningIntentRecognizerTests,PlanningConversationContextTests" ;;
  replay) tests="Chapter7SessionReplayTest" ;;
  eval) tests="PlanningIntentEvaluationTests" ;;
  all) tests="" ;;
  *) echo "用法: $0 events|cancel|revision|policy|isolation|rollback|intent|replay|eval|all" >&2; exit 2 ;;
esac

project_root="$(cd "$(dirname "$0")/../.." && pwd)"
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

args=(-f "$pom_file" -Dmaven.repo.local="$local_repository" -Dmaven.compiler.fork=true)
if [[ -n "$tests" ]]; then args+=(-Dtest="$tests"); fi
if [[ "$group" == "eval" ]]; then args+=(-Dlooptrip.eval=true); fi
args+=(test)
"$maven_command" "${args[@]}"
