#!/usr/bin/env bash
# Run a Gradle command and retry (up to 3 attempts) only on transient dependency download errors
# (Maven Central 429 Too Many Requests / connection errors). Real build or test failures stop at once.
# Usage: ci/gradle_retry.sh <log-file> <command...>
set -uo pipefail
LOG="${1:?log file}"; shift
for attempt in 1 2 3; do
  if "$@" 2>&1 | tee "$LOG"; then exit 0; fi
  if ! grep -qE "Could not resolve|Could not download|Could not GET|429 Too Many Requests|status code 429|Read timed out|Connection reset" "$LOG"; then
    exit 1
  fi
  echo "::warning::Transient dependency download error (attempt $attempt); retrying in $((attempt * 15))s"
  sleep $((attempt * 15))
done
exit 1
