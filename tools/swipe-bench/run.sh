#!/usr/bin/env bash
# The swipe decoder bench (#432), the JVM port of iOS's tools/swipe-bench: runs SwipeBench (a JUnit
# test, skipped unless SWIPE_BENCH is set) and prints the table. Settings go through the
# environment, see SwipeBench.kt's header:
#   tools/swipe-bench/run.sh                                        # en, fr, es and de, the four finger styles
#   SWIPE_BENCH_LANGS=fr SWIPE_BENCH_STYLES=typical tools/swipe-bench/run.sh
# Writes build/swipe-bench/report.md and one TSV per language and style (word, word before,
# readings, ms).
set -euo pipefail
cd "$(dirname "$0")/../.."
export SWIPE_BENCH=1
./gradlew :ime:testDebugUnitTest --tests 'dev.pivisolutions.dictus.ime.spatial.bench.SwipeBench' --rerun -q
cat "${SWIPE_BENCH_OUT:-build/swipe-bench}/report.md"
