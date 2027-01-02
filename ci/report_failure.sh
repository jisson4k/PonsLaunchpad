#!/usr/bin/env bash
# Write a CI job failure (failing test / lint error / last log lines) to:
#   1. $GITHUB_STEP_SUMMARY
#   2. a GitHub ::error:: annotation
#   3. proof/ci-fail-<label>.md committed back to pons-flash with [skip ci]
# Job logs need admin rights, so this file is the durable failure record.
# Usage: ci/report_failure.sh <label> <log-file-or-empty>
set -uo pipefail
LABEL="${1:?label}"
LOG="${2:-}"
RUN_ID="${GITHUB_RUN_ID:-local}"
RUNTIME_VERSION="${RUNTIME_VERSION:-1.6.0}"
OUT="proof/ci-fail-${LABEL}.md"
mkdir -p proof
{
  echo "<!-- Flash v${RUNTIME_VERSION} · CI run ${RUN_ID} · failed job: ${LABEL} -->"
  echo "# CI failure: ${LABEL} (run ${RUN_ID})"
  echo
  echo "- Workflow: ${GITHUB_WORKFLOW:-local}"
  echo "- Job: ${GITHUB_JOB:-local}"
  echo "- Commit: ${GITHUB_SHA:-local}"
  echo
  echo "## Failing tests"
  found=0
  if [ -d app/build/test-results/testDebugUnitTest ]; then
    while IFS= read -r f; do
      found=1
      echo "### $(basename "$f")"
      echo '```'
      head -c 12000 "$f"
      echo
      echo '```'
    done < <(grep -rlE '<(failure|error)' app/build/test-results/testDebugUnitTest 2>/dev/null || true)
  fi
  if [ "$found" -eq 0 ]; then echo "No failing test XML found."; fi
  echo
  echo "## Lint"
  if [ -f app/build/reports/lint-results-debug.txt ]; then
    echo '```'
    head -c 8000 app/build/reports/lint-results-debug.txt
    echo
    echo '```'
  else
    echo "No lint text report found."
  fi
  echo
  echo "## Last 100 log lines"
  echo '```'
  if [ -n "$LOG" ] && [ -f "$LOG" ]; then tail -n 100 "$LOG"; else echo "No log file captured."; fi
  echo '```'
} > "$OUT"
FIRST=$(grep -m1 -E "FAILED|FAILURE|error:" "$OUT" | head -c 300 || true)
echo "::error title=CI failure ${LABEL}::${FIRST:-See proof/${OUT##*/}}" || true
if [ -n "${GITHUB_STEP_SUMMARY:-}" ]; then
  {
    echo "## CI failure: ${LABEL}"
    echo "See committed proof/${OUT##*/} in the repository."
    echo '```'
    tail -n 60 "$OUT"
    echo '```'
  } >> "$GITHUB_STEP_SUMMARY" || true
fi
git config user.name "github-actions[bot]" || true
git config user.email "41898282+github-actions[bot]@users.noreply.github.com" || true
git add "$OUT" || true
if ! git diff --cached --quiet; then
  git commit -m "proof: record failed ${LABEL} job from CI run ${RUN_ID} [skip ci]" || true
  for attempt in 1 2 3; do
    if git push origin HEAD:pons-flash 2>/dev/null; then echo "Pushed $OUT"; break; fi
    git pull --rebase --autostash origin pons-flash || true
    sleep 3
  done
fi
exit 0
