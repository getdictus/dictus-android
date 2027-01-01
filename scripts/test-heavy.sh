#!/usr/bin/env bash
# Tests of scripts/heavy.sh, about 10 s: scripts/test-heavy.sh [group]
# The groups run side by side, each in a temporary folder with its own lock and memory file, never
# /tmp/dictus-gradle.lock. A group that hangs fails after 40 s. Linux only.
set -u
SELF="$(cd "$(dirname "$0")" && pwd)/$(basename "$0")"
HEAVY="$(dirname "$SELF")/heavy.sh"
groups="pass_through exclusion time_limit memory_low grace grace_killed deadline holder_named nested detached no_gap false_markers daemons signals terminal no_flock own_folder"

if [ $# -eq 0 ]; then
  T="$(mktemp -d)" || exit 73; trap 'rm -rf "${T:?}"' EXIT
  for group in $groups; do
    ( TMPDIR="$T" timeout 40 "$BASH" "$SELF" "$group" > "$T/$group.log" 2>&1; echo $? > "$T/$group.exit" ) &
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

# One group, in a temporary folder of its own. Nothing is written before the name is known.
known=""; for group in $groups; do [ "$*" != "$group" ] || known=1; done
[ -n "$known" ] || { echo "unknown group '$*', one of: $groups" >&2; exit 64; }
T="$(mktemp -d)" && cd "$T" || exit 73
trap 'rm -rf "${T:?}"' EXIT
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
  "$HEAVY" bash -c 'exit 75' 2> err; check "75 from the command: no NOT RUN message" "75 0" "$? $(grep -c 'NOT RUN' err)"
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
  # A leading zero is not octal.
  rm -f err   # it says "waiting" already
  HEAVY_WAIT_SECS=010 HEAVY_MIN_FREE_MB=010 "$HEAVY" true 2> err & local h=$!
  until_true grep -q waiting err; check "010 is 10 s" 1 "$(grep -c 'at most 10 s' err)"
  HEAVY_WAIT_SECS=08 HEAVY_MIN_FREE_MB=08 "$HEAVY" true 2>/dev/null; check "08 waits" 0 $?
  wait $h; check "010 waits" 0 $?
  wait
}

# What was missing comes back during the last pause, after the deadline: too late.
deadline() {
  memory 1000
  HEAVY_WAIT_SECS=1 "$HEAVY" touch ran 2> err & local h=$!
  until_true grep -q waiting err; sleep 1.3; memory 8000
  wait $h; check "memory back after the deadline" "75 no" "$? $(exists ran)"
  # flock itself says yes, but late: the lock is free, the time is over.
  mkdir slow; printf '#!/bin/bash\n[ "$1" != -n ] || exec "%s" "$@"\nsleep 1.2; exit 0\n' "$(command -v flock)" > slow/flock; chmod +x slow/flock
  flock "$L" bash -c 'touch busy; sleep 0.5' & until_true test -e busy
  HEAVY_WAIT_SECS=1 PATH="$T/slow:$PATH" "$HEAVY" touch ran 2>/dev/null; check "lock given after the deadline" "75 no" "$? $(exists ran)"
  wait; HEAVY_WAIT_SECS=0 "$HEAVY" touch now; check "0 s and all is free: runs" "0 yes" "$? $(exists now)"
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
  # Memory falls while queued on the lock, no grace: once it gets the lock it must let go of it.
  flock "$L" bash -c 'touch full; sleep 1.5' & until_true test -e full
  HEAVY_MEM_GRACE_SECS=0 "$HEAVY" touch late 2> err & local h=$!
  until_true grep -q 'waiting for the lock' err; memory 1000; until_true grep -q 'waiting for memory' err
  free; check "lock let go when memory fell meanwhile" 0 $?
  check "and not run" no "$(exists late)"
  memory 8000; wait $h; check "then runs" yes "$(exists late)"
}

# Memory is short when the lock comes: start "$HEAVY" "$@" (pid in h) and wait until it says so.
# A background job empties err only once it runs: without rm, the wait may read the last round's text.
short_with_lock() {
  memory 8000; rm -f full err
  flock "$L" bash -c 'touch full; until [ -e go ]; do sleep 0.05; done; rm go' & until_true test -e full
  # Started clean: bash starts a background job with INT ignored.
  ( trap - INT; exec "$HEAVY" "$@" ) 2> err & h=$!
  until_true grep -q 'waiting for the lock' err; memory 1000; touch go
  until_true grep -q 'keeping the lock' err
}

grace() {
  local h began
  HEAVY_MEM_GRACE_SECS=1m "$HEAVY" true 2>/dev/null; check "bad setting" 64 $?
  short_with_lock bash -c 'flock -n "$0" true || touch ran_under_lock' "$L"
  check "says why it keeps the lock, 60 s cut to the time left" 1 "$(grep -cE 'got the lock, but only 1000 MB available, 4096 needed: keeping the lock for at most ([1-9]|10) s' err)"
  free; check "the lock is kept" 1 $?
  check "and says since when" 1 "$(HEAVY_WAIT_SECS=0 HEAVY_MIN_FREE_MB=0 "$HEAVY" true 2>&1 | grep -cE 'held by: bash \(pid [0-9]+, in [^,]+, since 20')"
  check "not run while memory is low" no "$(exists ran_under_lock)"
  memory 8000; wait $h; check "memory back in time: runs, under the lock" "0 yes" "$? $(exists ran_under_lock)"
  check "never given back" 0 "$(grep -c -e 'giving the lock back' -e 'waiting for memory' err)"
  # Not back within the grace: as before, out of the lock, then in the queue again.
  HEAVY_MEM_GRACE_SECS=1 short_with_lock touch late
  until_true grep -q 'waiting for memory' err; free; check "not back: lock given back" 0 $?
  check "and says so" 1 "$(grep -c 'still only 1000 MB available: giving the lock back' err)"
  check "not run" no "$(exists late)"
  flock "$L" bash -c 'touch again; sleep 1' & until_true test -e again
  memory 8000; wait $h; check "queues again, then runs" "0 yes" "$? $(exists late)"
  # The longest wait is shorter than the grace.
  began=$SECONDS; HEAVY_WAIT_SECS=2 short_with_lock touch never
  wait $h; check "the longest wait ends the grace" "75 no yes" "$? $(exists never) $([ $((SECONDS - began)) -le 4 ] && echo yes)"
  free; check "lock free after it" 0 $?
  # 0 s: one try, no grace. The memory falls between the look at it and the lock.
  mkdir drops; printf '#!/bin/bash\necho "MemAvailable: 1024 kB" > "%s"\nexec "%s" "$@"\n' "$HEAVY_MEMINFO_FILE" "$(command -v flock)" > drops/flock; chmod +x drops/flock
  memory 8000; HEAVY_WAIT_SECS=0 PATH="$T/drops:$PATH" "$HEAVY" touch never 2> err
  check "0 s: no grace" "75 no 0" "$? $(exists never) $(grep -c 'keeping the lock' err)"
  # The lock file is replaced during the grace: the lock is void, it needs the new one.
  short_with_lock touch replaced
  : > new; mv new "$L"; flock "$L" bash -c 'touch new_held; sleep 3; touch new_done' & until_true test -e new_held
  memory 8000; wait $h; check "file replaced meanwhile: waits for the new lock" "0 yes" "$? $(exists new_done)"
}

# The sleep of the grace must not keep the lock of a heavy.sh that is gone.
grace_killed() {
  local sig code h
  for sig in KILL:137 TERM:143 INT:130 HUP:129; do
    code="${sig#*:}" sig="${sig%:*}"
    short_with_lock touch ran; sleep 0.2
    kill -$sig $h; wait $h 2>/dev/null; check "$sig during the grace" $code $?
    free; check "$sig: lock free at once" 0 $?
  done
  check "nothing run" no "$(exists ran)"
}

# Who holds the lock and since when, never a full command line.
holder_named() {
  local before after line
  who() { HEAVY_WAIT_SECS=0 "$HEAVY" true 2>&1 | grep 'held by: '; }
  before="$(date '+%F %H:%M')"
  "$HEAVY" bash -c 'touch in; until [ -e out ]; do sleep 0.1; done' a-secret & until_true test -e in
  after="$(date '+%F %H:%M')"; line="$(who)"
  check "a heavy.sh: name, folder, time" yes "$(grep -qE "held by: bash \\(pid [0-9]+, in $PWD, since ($before|$after)\\)" <<<"$line" && echo yes || echo "$line")"
  check "no arguments" 0 "$(grep -c a-secret <<<"$line")"
  touch out; wait
  # A plain flock writes nothing, and what heavy.sh left in the file is not about it.
  flock -o "$L" bash -c 'touch in2; until [ -e out2 ]; do sleep 0.1; done' a-secret & until_true test -e in2
  line="$(who)"
  check "a plain flock: at least" yes "$(grep -qE "held by: flock \\(pid [0-9]+, in $PWD, since at least 20[-0-9]+ [0-9:]+, when that process started" <<<"$line" && echo yes || echo "$line")"
  check "no arguments either" 0 "$(grep -c a-secret <<<"$line")"
  memory 1000; HEAVY_WAIT_SECS=1 "$HEAVY" true 2> err
  check "named while waiting for memory too" 1 "$(grep -c 'waiting for memory.*lock held by flock (pid' err)"
  touch out2; wait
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

# A call that outlives the command it came from, like a task of a Gradle daemon.
# leave <name> <seconds>: from inside heavy.sh, leave such a call behind and end once it runs.
detached() {
  cat > leave <<'S'
#!/bin/bash
(setsid "$HEAVY" bash -c "echo $1+ >> order; touch $1; sleep $2; echo $1- >> order" 2>> late.err &)
until [ -e "$1" ]; do sleep 0.05; done
S
  chmod +x leave; export HEAVY
  local outer
  for outer in "$HEAVY" "flock $L $HEAVY" "flock -o $L $HEAVY"; do
    rm -f guest order
    case "$outer" in
      "$HEAVY") "$HEAVY" ./leave guest 1 2> err & ;;
      *" -o "*) flock -o "$L" "$HEAVY" ./leave guest 1 2> err & ;;
      *) flock "$L" "$HEAVY" ./leave guest 1 2> err & ;;
    esac
    until_true test -e guest
    flock "$L" bash -c 'echo other >> order'
    check "lock kept until a detached call ends (${outer%%/*}heavy.sh)" "guest+ guest- other" "$(paste -sd' ' order)"
    wait
  done
  check "and it says why" 1 "$(grep -c 'keeping the lock' err)"

  # The build waits for its own detached task: queueing here would last until the time limit.
  HEAVY_WAIT_SECS=3 "$HEAVY" bash -c '(setsid "$HEAVY" bash -c "\"$HEAVY\" touch done" &); for _ in {1..40}; do [ ! -e done ] || exit 0; sleep 0.05; done; exit 1' 2>/dev/null
  check "a build waiting for its detached task" 0 $?

  # The holder ends first, someone else has the lock: a late call queues.
  rm -f order
  "$HEAVY" bash -c '(setsid bash -c "until [ -e taken ]; do sleep 0.05; done; \"$HEAVY\" bash -c \"echo late >> order\"" 2>/dev/null &)'
  flock "$L" bash -c 'touch taken; sleep 1; echo other >> order'
  until_true grep -q late order; check "a call after the holder's end queues" "other late" "$(paste -sd' ' order)"

  # A signal ends the wait for a detached call; that call goes on.
  rm -f guest order err
  "$HEAVY" ./leave guest 1 2> err & local h=$!
  until_true grep -q 'keeping the lock' err; kill -TERM $h; wait $h; check "TERM while keeping the lock" 143 $?
  until_true grep -q 'guest-' order; check "the detached call goes on" "guest+ guest-" "$(paste -sd' ' order)"
}

# Calls that arrive at any moment around the holder's end never meet another command.
no_gap() {
  local i
  printf '#!/bin/bash\necho x >> runs; mkdir solo || echo x >> overlaps; sleep 0.1; rmdir solo\n' > alone; chmod +x alone
  all_ran() { [ "$(wc -l < runs)" = "$1" ] && free; }
  export HEAVY
  for i in 0 1 2 3 4 5 6 7 8 9; do
    "$HEAVY" bash -c '(setsid bash -c "sleep 0.0$0; \"$HEAVY\" ./alone" &); sleep 0.08' "$i" 2>/dev/null &
    "$HEAVY" ./alone 2>/dev/null & "$HEAVY" ./alone 2>/dev/null & wait
    until_true all_ran $(( i * 3 + 3 ))
  done
  check "around the holder's end: all run, no overlap" "30 no" "$(wc -l < runs) $(exists overlaps)"
}

false_markers() {
  local stale me marker
  stale="$("$HEAVY" bash -c 'echo "$HEAVY_LOCK_HOLDER"')"
  check "the marker looks as expected" yes "$([[ "$stale" =~ ^[0-9]+:[0-9]+$ ]] && echo yes || echo no)"
  me="$$:$(sed 's/.*) //' /proc/$$/stat | cut -d' ' -f20)"
  touch other
  flock "$L" bash -c 'touch taken; until [ -e done ]; do sleep 0.1; done' & until_true test -e taken
  for marker in "$stale" "$me" 1 x : "1:"; do
    HEAVY_LOCK_HOLDER="$marker" HEAVY_WAIT_SECS=0 "$HEAVY" true 2>/dev/null
    check "false marker '${marker//[0-9]/N}' is no pass" 75 $?
  done
  HEAVY_LOCK_FILE=other HEAVY_WAIT_SECS=0 "$HEAVY" bash -c 'HEAVY_LOCK_FILE="$1" "$0" true' "$HEAVY" "$L" 2>/dev/null
  check "holding another lock is no pass" 75 $?
  # An open descriptor that never got the lock is no pass either.
  ( exec 9>"$L"; HEAVY_WAIT_SECS=0 "$HEAVY" true 2>/dev/null ); check "descriptor open but not locked" 75 $?
  touch done; wait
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

# In the foreground of a real terminal, an INT reaches the command once, by Ctrl-C (the whole group
# gets it) or sent to heavy.sh alone, twice in a row too. Ctrl-C also stops the
# calling script; bash goes on after an INT that it did not get itself.
terminal() {
  python3 -I - "$HEAVY" <<'P'
import os, pty, signal, sys, time
def until(done):
    for _ in range(100):
        if done(): return
        time.sleep(0.05)
def lines(name): return len(open(name).readlines()) if os.path.exists(name) else 0
command = """echo $PPID > heavy.pid; read -r line; echo "$line" > typed
trap "echo x >> got; [ \\$(wc -l < got) -lt 2 ] || exit 130" INT
touch ready; for _ in {1..80}; do sleep 0.1; done"""
for way in "ctrlc", "pid":
    os.mkdir(way); os.chdir(way)
    pid, tty = pty.fork()
    if pid == 0:
        os.execvp("bash", ["bash", "-c", '"$0" bash -c "$1"; touch went_on', sys.argv[1], command])
    os.write(tty, b"hello\n")
    until(lambda: os.path.exists("ready"))
    for n in 1, 2:
        if way == "ctrlc": os.write(tty, b"\x03")
        else: os.kill(int(open("heavy.pid").read()), signal.SIGINT)
        until(lambda: lines("got") >= n)
        time.sleep(0.4)   # a second copy of the same signal would land here
        open("counts", "a").write(f"{lines('got')} ")
    os.waitpid(pid, 0)
    os.chdir("..")
P
  local way
  for way in ctrlc pid; do
    check "$way: the command reads the terminal" hello "$(cat $way/typed)"
    check "$way: each INT reaches the command once" "1 2 " "$(cat $way/counts)"
  done
  check "ctrlc: the calling script stops" no "$(exists ctrlc/went_on)"
}

# macOS: one warning, then the command runs.
no_flock() {
  local tool err
  mkdir bin; for tool in bash uname; do ln -s "$(command -v $tool)" bin/; done
  err="$(PATH="$T/bin" "$HEAVY" bash -c 'exit 11' 2>&1)"; check "exit code" 11 $?
  check "one warning" 1 "$(grep -c 'without the lock' <<<"$err")"
}

# A group run alone, or a wrong name, leaves the caller's folder as it was.
own_folder() {
  mkdir mine; cd mine || exit 1; echo precious | tee meminfo > ready
  "$SELF" no_flock > ../log; check "a group alone passes" "0 2" "$? $(grep -c '^ok' ../log)"
  "$SELF" no_such_group 2>/dev/null; check "unknown group" 64 $?
  "$SELF" 'no_flock own_folder' 2>/dev/null; check "two names in one argument" 64 $?
  check "the caller's folder is untouched" "meminfo ready precious precious" "$(ls | paste -sd' ') $(cat meminfo ready | paste -sd' ')"
}

"$1"
exit "$failed"
