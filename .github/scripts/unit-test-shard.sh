#!/usr/bin/env bash
# Runs one part of `./gradlew test`, so that CI plays the parts side by side.
#
# Usage: unit-test-shard.sh <shard> [gradle arguments]
#        unit-test-shard.sh --check <workflow file>
#
# The parts always add up to `./gradlew test`: `others` is `test` minus the tasks named below,
# so a new module, flavor or variant lands in it without a change here. Gradle fails on a task
# name that no longer exists. --check fails when the workflow does not run every part.
set -euo pipefail

# The longest test tasks, one part each. Everything else is quick and shares `others`.
declare -A SHARDS=(
  [app-libre]=:app:testLibreDebugUnitTest
  [app-playstore]=:app:testPlaystoreDebugUnitTest
  [ime-debug]=:ime:testDebugUnitTest
  [ime-release]=:ime:testReleaseUnitTest
)

if [[ ${1:-} == --check ]]; then
  want=$(printf '%s\n' "${!SHARDS[@]}" others | sort)
  have=$(sed -nE 's/^ +shard: \[ (.*) \]$/\1/p' "$2" | tr -d ' ' | tr ',' '\n' | sort)
  if [[ $want != "$have" ]]; then
    echo "The shards of $2 are not those of unit-test-shard.sh, some tests would not run (< script, > workflow):"
    diff <(echo "$want") <(echo "$have") || true
    exit 1
  fi
  echo "$2 runs every shard: $(tr '\n' ' ' <<< "$want")"
  exit
fi

shard=${1:?shard name}
shift
if [[ $shard == others ]]; then
  tasks=(test)
  for task in "${SHARDS[@]}"; do tasks+=(-x "$task"); done
else
  tasks=("${SHARDS[$shard]:?unknown shard $shard}")
fi
set -x
./gradlew "${tasks[@]}" "$@"
