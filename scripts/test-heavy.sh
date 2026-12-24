#!/usr/bin/env bash
# Tests of scripts/heavy.sh, about 10 s: scripts/test-heavy.sh
# The groups run side by side, each with a lock file and a memory file of its own, never
# /tmp/dictus-gradle.lock. A group that hangs fails after 40 s. Linux only.
set -u
SELF="$(cd "$(dirname "$0")" && pwd)/$(basename "$0")"
HEAVY="$(dirname "$SELF")/heavy.sh"
groups="pass_through exclusion time_limit memory_low nested false_markers daemons signals terminal no_flock"

if [ $# -eq 0 ]; then
  T="$(mktemp -d)"; trap 'rm -rf "${T:?}"' EXIT
  for group in $groups; do
    mkdir "$T/$group"
    ( cd "$T/$group" && timeout 40 "$BASH" "$SELF" "$group" > "$T/$group.log" 2>&1; echo $? > "$T/$group.exit" ) &
  done
  wait
  failed=0
  for group in $groups; do
    echo "--- $group"; cat "$T/$group.log"
    [ "$(cat "$T/$group.exit")" = 0 ] || { echo "FAIL group $group: exit $(cat "$T/$group.exit") (124 = hung)"; failed=1; }
  done
  [ "$failed" = 0 ] && echo "ALL OK: $(cat "$T"/*.log | grep -c '^ok') checks" || echo FAILED
  exit "$failed"
fi

# One group, in the empty folder made for it above.
T="$PWD"
unset HEAVY_LOCK_HOLDER
export HEAVY_LOCK_FILE="$T/lock file" HEAVY_MEMINFO_FILE="$T/meminfo" HEAVY_MIN_FREE_MB=4096 HEAVY_WAIT_SECS=10
L="$HEAVY_LOCK_FILE"
memory() { printf 'MemTotal: 99999999 kB\nMemAvailable: %s kB\n' $(( $1 * 1024 )) > meminfo.new; mv meminfo.new meminfo; }
free() { flock -n "$L" true; }
until_true() { local _; for _ in $(seq 200); do "$@" 2>/dev/null && return 0; sleep 0.05; done; return 1; }
exists() { [ -e "$1" ] && echo yes || echo no; }
failed=0
check() { if [ "$2" = "$3" ]; then echo "ok   $1"; else echo "FAIL $1: expected [$2], got [$3]"; failed=1; fi; }
memory 8000

pass_through() {
  "$HEAVY" bash -c 'exit 37'; check "exit code" 37 $?
  "$HEAVY" no-such-command 2>/dev/null; check "unknown command" 127 $?
  check "arguments" '[a b][][*][-n]' "$("$HEAVY" printf '[%s]' 'a b' '' '*' -n)"
  check "stdin" "hello" "$(echo hello | "$HEAVY" cat)"
  check "silent when nothing is waited for" "" "$("$HEAVY" true 2>&1)"
  "$HEAVY" 2>/dev/null; check "no command" 64 $?
  HEAVY_WAIT_SECS=5m "$HEAVY" true 2>/dev/null; check "bad setting" 64 $?
}

exclusion() {
  flock "$L" bash -c 'touch held; sleep 1; echo flock >> order' & until_true test -e held
  "$HEAVY" bash -c 'echo heavy >> order' 2> err; check "waits for a plain flock" "flock heavy" "$(paste -sd' ' order)"
  check "one waiting line, naming the holder" 1 "$(grep -c 'waiting for the lock.*(pid' err)"
  "$HEAVY" bash -c 'touch in; sleep 1' & until_true test -e in
  free; check "a plain flock is kept out" 1 $?
  wait; free; check "lock free afterwards" 0 $?
  for _ in 1 2 3 4; do "$HEAVY" bash -c 'echo x >> runs; mkdir solo || echo x >> overlaps; sleep 0.2; rmdir solo' 2>/dev/null & done; wait
  check "four at once all run" 4 "$(wc -l < runs)"
  check "and never overlap" no "$(exists overlaps)"
}

time_limit() {
  flock "$L" bash -c 'touch busy; sleep 4' & until_true test -e busy
  HEAVY_WAIT_SECS=1 "$HEAVY" touch ran 2> err; check "lock timeout" 75 $?
  check "command not run" no "$(exists ran)"
  check "message: holder and memory" 2 "$(grep -c -e 'held by: .*(pid' -e 'available: 8000 MB, needed: 4096' err)"
  HEAVY_WAIT_SECS=0 "$HEAVY" touch ran 2>/dev/null; check "0 s tries once" 75 $?
  wait
}

memory_low() {
  memory 1000
  HEAVY_WAIT_SECS=1 "$HEAVY" touch ran 2> err; check "memory timeout" 75 $?
  check "one waiting line for memory" 1 "$(grep -c 'waiting for memory' err)"
  HEAVY_MIN_FREE_MB=0 "$HEAVY" true; check "memory check off" 0 $?
  "$HEAVY" touch enough 2>/dev/null & sleep 0.5
  free; check "lock free while waiting for memory" 0 $?
  check "not run while memory is low" no "$(exists enough)"
  memory 8000; wait $!; check "runs once memory is back" yes "$(exists enough)"
  # Memory falls while queued on the lock: once it gets the lock it must let go of it.
  flock "$L" bash -c 'touch full; sleep 1.5' & until_true test -e full
  "$HEAVY" touch late 2> err & local h=$!
  until_true grep -q 'waiting for the lock' err; memory 1000; until_true grep -q 'waiting for memory' err
  free; check "lock let go when memory fell meanwhile" 0 $?
  check "and not run" no "$(exists late)"
  memory 8000; wait $h; check "then runs" yes "$(exists late)"
}

nested() {
  export HEAVY_WAIT_SECS=1
  "$HEAVY" "$HEAVY" "$HEAVY" bash -c 'exit 5'; check "nested in itself" 5 $?
  flock "$L" "$HEAVY" bash -c 'exit 6'; check "under flock" 6 $?
  flock -o "$L" "$HEAVY" bash -c 'exit 7'; check "under flock -o" 7 $?
  ( exec 9>"$L"; flock 9; "$HEAVY" bash -c 'exit 8' ); check "under exec 9>lock; flock 9" 8 $?
  "$HEAVY" bash -c '(setsid bash -c "sleep 0.3; \"$0\" true; echo \$? > orphan" "$0" &); sleep 1.5' "$HEAVY"
  check "detached child, by the marker" 0 "$(cat orphan)"
  memory 1000; flock "$L" "$HEAVY" true 2> err; check "low memory under the lock: does not wait" 0 $?
  check "but says so" 1 "$(grep -c 'warning: 1000 MB' err)"
}

false_markers() {
  local stale me marker
  stale="$("$HEAVY" bash -c 'echo "$HEAVY_LOCK_HOLDER"')"
  check "the marker looks as expected" yes "$([[ "$stale" =~ ^[0-9]+:[0-9]+$ ]] && echo yes || echo no)"
  me="$$:$(sed 's/.*) //' /proc/$$/stat | cut -d' ' -f20)"
  touch other
  flock "$L" bash -c 'touch taken; sleep 5' & until_true test -e taken
  for marker in "$stale" "$me" 1 x : "1:"; do
    HEAVY_LOCK_HOLDER="$marker" HEAVY_WAIT_SECS=0 "$HEAVY" true 2>/dev/null
    check "false marker '${marker//[0-9]/N}' is no pass" 75 $?
  done
  HEAVY_LOCK_FILE=other HEAVY_WAIT_SECS=0 "$HEAVY" bash -c 'HEAVY_LOCK_FILE="$1" "$0" true' "$HEAVY" "$L" 2>/dev/null
  check "holding another lock is no pass" 75 $?
  # An open descriptor that never got the lock is no pass either.
  ( exec 9>"$L"; HEAVY_WAIT_SECS=0 "$HEAVY" true 2>/dev/null ); check "descriptor open but not locked" 75 $?
  wait
}

daemons() {
  flock "$L" bash -c 'sleep 1.5 & true'
  free; check "control: a daemon keeps a plain flock" 1 $?
  wait; until_true free
  "$HEAVY" bash -c 'sleep 2 & true'; free; check "not under heavy.sh" 0 $?
  flock "$L" "$HEAVY" bash -c 'sleep 2 & true'; free; check "nor under flock + heavy.sh" 0 $?
}

signals() {
  local sig h
  for sig in INT TERM HUP; do
    rm -f ready got
    # bash starts a background job with INT ignored, and an ignored signal cannot be caught: start it clean.
    ( trap - INT; exec "$HEAVY" bash -c 'trap "echo $0 >> got; exit 9" $0; touch ready; while :; do sleep 0.1; done' $sig ) & h=$!
    until_true test -e ready; kill -$sig $h; wait $h; check "$sig: the command's own exit code" 9 $?
    check "$sig reaches the command once" $sig "$(paste -sd' ' got)"
  done
  "$HEAVY" bash -c 'touch plain; exec sleep 5' & h=$!; until_true test -e plain; kill -TERM $h; wait $h
  check "TERM on a command without a handler" 143 $?
  free; check "lock free after a signal" 0 $?
  flock "$L" bash -c 'touch busy; sleep 1.5' & until_true test -e busy
  "$HEAVY" touch ran 2> err & h=$!; until_true grep -q waiting err; kill -TERM $h; wait $h
  check "TERM while queued" 143 $?
  wait; free; check "lock free after it" 0 $?
  check "nothing run after it" no "$(exists ran)"
}

# Ctrl-C from a real terminal: the command gets it once, and the calling script stops.
terminal() {
  python3 -I - "$HEAVY" <<'P'
import os, pty, sys, time
pid, tty = pty.fork()
if pid == 0:
    os.execvp("bash", ["bash", "-c", '"$0" bash -c \'trap "echo x >> ctrlc; exit 130" INT; touch ready; while :; do sleep 0.1; done\'; touch went_on', sys.argv[1]])
for _ in range(200):
    if os.path.exists("ready"): break
    time.sleep(0.05)
os.write(tty, b"\x03")
os.waitpid(pid, 0)
P
  check "Ctrl-C reaches the command once" 1 "$(wc -l < ctrlc)"
  check "Ctrl-C stops the calling script" no "$(exists went_on)"
}

# macOS: one warning, then the command runs.
no_flock() {
  local tool err
  mkdir bin; for tool in bash uname; do ln -s "$(command -v $tool)" bin/; done
  err="$(PATH="$T/bin" "$HEAVY" bash -c 'exit 11' 2>&1)"; check "exit code" 11 $?
  check "one warning" 1 "$(grep -c 'without the lock' <<<"$err")"
}

"$1"
exit "$failed"
