#!/usr/bin/env bash
# Copy proof reports produced by a CI job into proof/ and commit them to pons-flash.
# The commit uses [skip ci] so it does not start a new workflow run.
# Usage: ci/commit_proof.sh <source-dir> <label>
set -euo pipefail
SRC="${1:?source dir}"
LABEL="${2:-proof}"
RUN_ID="${GITHUB_RUN_ID:-local}"
RUNTIME_VERSION="${RUNTIME_VERSION:-1.6.0}"
if [ ! -d "$SRC" ]; then
  echo "::error::Proof source dir $SRC is missing"
  exit 1
fi
mkdir -p proof
copied=0
copy_if() {
  local from="$1" to="$2"
  if [ -f "proof/$to" ] && [ -f "$from" ]; then
    : # previewed below
  fi
  if [ -f "$from" ]; then
    if [ -f "proof/$to" ] && grep -q "run $RUN_ID" "proof/$to" 2>/dev/null; then return 0; fi
    { echo "<!-- Flash v$RUNTIME_VERSION · CI run $RUN_ID · job $LABEL -->"; cat "$from"; } > "proof/$to"
    copied=$((copied + 1))
  fi
}
case "$LABEL" in
  *live*)
    copy_if "$SRC/trades.jsonl" "trades.jsonl"
    copy_if "$SRC/TRADES.md" "TRADES.md"
    copy_if "$SRC/near-miss.md" "near-miss.md"
    copy_if "$SRC/summary.md" "live-scan-summary.md"
    ;;
  *soak*)
    copy_if "$SRC/soak-proof.md" "soak.md"
    ;;
  *emulator*)
    copy_if "$SRC/emulator-proof.md" "emulator.md"
    ;;
esac
if [ "$copied" -eq 0 ]; then
  echo "No proof files to copy for $LABEL (source $SRC)"
  ls -la "$SRC" || true
  # A proof job must not pass without writing its report.
  echo "::error::Expected proof files missing in $SRC for $LABEL"
  exit 1
fi
git config user.name "github-actions[bot]"
git config user.email "41898282+github-actions[bot]@users.noreply.github.com"
git add proof
if git diff --cached --quiet; then
  echo "Proof files already up to date"
  exit 0
fi
git commit -m "proof: $LABEL reports from CI run $RUN_ID [skip ci]"
# Another proof job may have pushed at the same time: pull with rebase, then retry once.
for attempt in 1 2 3; do
  if git push origin HEAD:pons-flash 2>/dev/null; then
    echo "Pushed proof commit for $LABEL (run $RUN_ID)"
    exit 0
  fi
  git pull --rebase --autostash origin pons-flash || true
  sleep 3
done
echo "::warning::Could not push proof commit; reports remain in the job artifact"
exit 0
