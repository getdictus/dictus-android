#!/usr/bin/env bash
SP=$(cd "$(dirname "$0")/.." && pwd); cd "$SP"
for p in "audit365_tab8 tab8 threebutton 0 1" "audit365_tab11 tab11 gestural 1 0" "audit365_fold fold-ouvert gestural 0 1" "dictus_api35 phone-api35 keep 0 1"; do
  set -- $p
  [ -n "${ONLY:-}" ] && [ "$ONLY" != "$2" ] && continue
  echo "=== $2 $(date +%T)"; bin/run.sh "$@" > "$SP/run-$2.log" 2>&1; tail -3 "$SP/run-$2.log"
done
