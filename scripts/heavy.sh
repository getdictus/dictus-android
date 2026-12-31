#!/usr/bin/env bash
# Run one heavy command (Gradle or native build) at a time on a shared machine:
# take the machine's lock, wait for enough free memory, run the command, give its exit code back.
#
#   scripts/heavy.sh ./gradlew assembleLibreDebug
#
# An emulator session holds this lock too, for as long as the emulator runs, but takes it itself:
# `emulator-mic.sh start` (verify-dictus-android skill) is never called under this script, and
# refuses to be. Order: this lock, then the emulator lock (CLAUDE.md, "One heavy job at a time").
#
#   HEAVY_LOCK_FILE     lock file, default /tmp/dictus-gradle.lock. It is a plain flock on that file,
#                       so `flock /tmp/dictus-gradle.lock <command>` and this script exclude each other.
#   HEAVY_MIN_FREE_MB   MemAvailable needed to start, default 4096: a debug build here is a 2 GB Gradle
#                       heap, a Kotlin daemon and clang. 0 turns the memory check off.
#   HEAVY_WAIT_SECS     longest wait in all, lock and memory together, default 1800. 0 tries once.
#   HEAVY_MEM_GRACE_SECS  how long the lock is kept while memory is short, default 60, within the
#                       longest wait. 0 gives the lock back at once.
#
# Exit code: the command's own. 75 = the wait ran out (EX_TEMPFAIL: try again later). 64 = wrong
# usage. 73 = the lock file cannot be used. The command may exit 75 too: only the message
# "heavy.sh: gave up ... NOT RUN" proves that nothing ran.
#
# - While it waits it says who holds the lock (pid, name, folder) and since when.
# - Memory is waited for without the lock, then this script queues. If memory is short when the lock
#   comes, it keeps the lock for a minute at most: what the last job used is often back within
#   seconds, and a new turn in the queue can take an hour. Then: release, wait, queue again.
# - Called under the lock already (by this script, `flock`, or `exec 9>lock; flock 9`), it runs the
#   command at once. It asks the kernel which process holds the lock, so a stale marker proves nothing.
# - A call that outlives the command it came from (a task of a Gradle daemon) registers with the
#   heavy.sh above it, which keeps the lock until that call ends. Too late to register: it queues.
# - The command does not inherit the lock's descriptor: a daemon it leaves behind (adb, qemu) cannot
#   keep the lock. So the lock covers the command, not what it leaves in the background. That is why
#   the session of `emulator-mic.sh` stays in the foreground, under this script, with its emulator.
# - INT, TERM and HUP reach the command; once it has ended, they end the wait for registered calls.
#   Nothing else is ever killed; the lock file is never deleted.
# - Without flock or /proc (macOS, Windows) there is no guard: one warning, then the command runs.
set -u

LOCK="${HEAVY_LOCK_FILE:-/tmp/dictus-gradle.lock}"
GUESTS="$LOCK.guests"   # flock shared by the registered calls, exclusive by the heavy.sh that is leaving
MIN_FREE_MB="${HEAVY_MIN_FREE_MB:-4096}"
WAIT_SECS="${HEAVY_WAIT_SECS:-1800}"
MEMINFO="${HEAVY_MEMINFO_FILE:-/proc/meminfo}"   # replaced by the tests only
MEM_GRACE_SECS="${HEAVY_MEM_GRACE_SECS:-60}"
MEM_POLL_SECS=2

say() { echo "heavy.sh: $*" >&2; }

if [ $# -eq 0 ]; then
  say "usage: scripts/heavy.sh <command> [arguments...] (settings: see the top of the script)"; exit 64
fi
for setting in "HEAVY_MIN_FREE_MB=$MIN_FREE_MB" "HEAVY_WAIT_SECS=$WAIT_SECS" "HEAVY_MEM_GRACE_SECS=$MEM_GRACE_SECS"; do
  case "${setting#*=}" in ''|*[!0-9]*) say "$setting is not a whole number"; exit 64 ;; esac
done
# 08 and 010 are 8 and 10, not octal
MIN_FREE_MB=$((10#$MIN_FREE_MB)) WAIT_SECS=$((10#$WAIT_SECS)) MEM_GRACE_SECS=$((10#$MEM_GRACE_SECS))

if ! command -v flock >/dev/null 2>&1 || [ ! -d /proc/self/fdinfo ]; then
  say "warning: no flock or no /proc here ($(uname -s)): running without the lock and without the memory check"
  exec "$@"
fi

# Is one of this process's descriptors the lock file, with the lock on it?
holds_lock() {
  local fd
  for fd in "/proc/$1/fd"/*; do
    [ "$fd" -ef "$LOCK" ] && grep -q '^lock:.*FLOCK.*WRITE' "/proc/$1/fdinfo/${fd##*/}" 2>/dev/null && return 0
  done
  return 1
}

# Fields after "pid (comm) ", as comm may hold spaces: 2 = parent, 20 = start time.
stat_field() {
  local line
  line="$(cat "/proc/$1/stat" 2>/dev/null)" || return 1
  echo "${line##*) }" | cut -d' ' -f"$2"
}

under_lock() {
  local pid="$$"
  while [ -n "$pid" ] && [ "$pid" -gt 1 ]; do
    holds_lock "$pid" && return 0
    pid="$(stat_field "$pid" 2)"
  done
  return 1
}

# Time left in 1/100 s, from a clock that nobody sets.
now() { local up _; read -r up _ </proc/uptime; echo $((10#${up/./})); }
started="$(now)"
left() { local l=$(( WAIT_SECS * 100 - $(now) + started )); echo $(( l > 0 ? l : 0 )); }
# Rounded up to whole seconds: flock reads decimals in the user's locale.
left_secs() { echo $(( ($(left) + 99) / 100 )); }

# Wait for the child $1. A signal ends the child and this script at once.
wait_for_child() {
  local sig rc
  for sig in INT TERM HUP; do trap "kill $1 2>/dev/null; trap - $sig; kill -$sig $$" "$sig"; done
  wait "$1"; rc=$?
  trap - INT TERM HUP
  return "$rc"
}
queue() { flock "$@" & wait_for_child $!; }
# One look at the memory every MEM_POLL_SECS, or after $1 hundredths of a second if that is sooner.
# The sleep outlives a kill -9 of this script: without close_locks it would keep the lock.
pause() {
  local cs=$(( $1 < MEM_POLL_SECS * 100 ? $1 : MEM_POLL_SECS * 100 ))
  ( close_locks; LC_ALL=C exec sleep "$(( cs / 100 )).$(printf %02d $(( cs % 100 )))" ) & wait_for_child $!
}

guests_fd=""
open_guests() { { [ -e "$GUESTS" ] || : >>"$GUESTS"; } && exec {guests_fd}<"$GUESTS"; }

# HEAVY_LOCK_HOLDER is pid:start time of a heavy.sh that runs under the lock. It accepts calls for as
# long as it has $GUESTS open. It leaves with an exclusive flock on it, and the kernel empties its
# list of descriptors before it lets go of any lock: no call can register with one that is leaving.
accepts_calls() {
  local marker="${HEAVY_LOCK_HOLDER:-}" pid fd
  pid="${marker%%:*}"
  case "$pid" in ''|*[!0-9]*) return 1 ;; esac
  [ "$(stat_field "$pid" 20)" = "${marker#*:}" ] || return 1
  for fd in "/proc/$pid/fd"/*; do [ "$fd" -ef "$GUESTS" ] && return 0; done
  return 1
}
register() {
  accepts_calls && open_guests || return 1
  queue -s -w "$(left_secs)" "$guests_fd" && accepts_calls && return 0
  exec {guests_fd}<&-; guests_fd=""
  return 1
}

leading=""
lead() {
  open_guests || say "warning: cannot use $GUESTS: a detached call of heavy.sh will queue for the lock"
  leading=1
  export HEAVY_LOCK_HOLDER="$$:$(stat_field $$ 20)"
}
wait_for_guests() {
  [ -n "$leading" ] && [ -n "$guests_fd" ] || return 0
  flock -n "$guests_fd" && return 0
  say "the command ended; keeping the lock for the heavy.sh calls it left in the background"
  queue "$guests_fd"
}

# pid, name, folder and time only: a full command line may hold a secret. The time is the one that a
# heavy.sh wrote in the lock file when it took the lock. Any other holder wrote nothing, and what is
# left in the file is not about it: its process started before it had the lock, and that is all we know.
holders() {
  local dir pid out="" marker="" at="" since
  read -r marker at 2>/dev/null <"$LOCK"
  for dir in /proc/[0-9]*; do
    pid="${dir#/proc/}"
    holds_lock "$pid" || continue
    if [ "$marker" = "$pid:$(stat_field "$pid" 20)" ] && [[ "$at" =~ ^[0-9]+$ ]]; then
      printf -v since 'since %(%F %H:%M)T' "$at"
    else
      since="$(ps -o etimes= -p "$pid" 2>/dev/null)"
      printf -v since 'since at least %(%F %H:%M)T, when that process started: it may have waited first' $(( $(date +%s) - ${since:-0} ))
    fi
    out="$out${out:+, }$(cat "$dir/comm" 2>/dev/null) (pid $pid, in $(readlink "$dir/cwd" 2>/dev/null), $since)"
  done
  echo "${out:-nobody visible}"
}

available_mb() { awk '/^MemAvailable:/ { print int($2 / 1024) }' "$MEMINFO" 2>/dev/null; }

enough_memory() {
  local free
  [ "$MIN_FREE_MB" -gt 0 ] || return 0
  free="$(available_mb)"
  [ -z "$free" ] || [ "$free" -ge "$MIN_FREE_MB" ]   # unknown: warned about once, below
}

lock_fd=""
drop_lock() { [ -z "$lock_fd" ] || exec {lock_fd}<&-; lock_fd=""; }

# For a child: the lock's descriptors, also one that a `flock` parent handed down, would outlive us.
close_locks() {
  local fd
  for fd in "/proc/$BASHPID/fd"/*; do
    if [ "$fd" -ef "$LOCK" ] || [ "$fd" -ef "$GUESTS" ]; then fd="${fd##*/}"; exec {fd}<&-; fi
  done
}

# Did an INT go to the whole process group (Ctrl-C) or to this process only? The witness, an idle
# process of the group, tells: the first deadly signal it got is the one it dies of.
witness=""
start_witness() {
  ( trap - INT; close_locks; exec tail --pid=$$ -f /dev/null ) </dev/null >/dev/null 2>&1 &
  witness=$!
}
stop_witness() { { kill -KILL "$witness"; wait "$witness"; } 2>/dev/null; }
group_got_int() { local rc; stop_witness; rc=$?; start_witness; [ "$rc" -eq 130 ]; }

# Run the command as a child, so that this process keeps the lock and passes signals on.
run() {
  local child rc signalled="" fatal=""
  forward() {
    signalled=1; [ "$1" != INT ] || fatal=INT
    # The command already has an INT that went to the group.
    [ "$1" = INT ] && [ -z "$early" ] && group_got_int || kill -"$1" "$child" 2>/dev/null
  }
  # A signal that lands before the command exists is remembered, not lost.
  local early="" sig
  trap 'early=INT' INT; trap 'early=TERM' TERM; trap 'early=HUP' HUP
  start_witness
  ( trap - INT QUIT TERM HUP; close_locks; exec -- "$@" ) <&0 &
  child=$!
  for sig in INT TERM HUP; do trap "forward $sig" "$sig"; done
  [ -z "$early" ] || forward "$early"
  early=""
  while :; do
    signalled=""
    wait "$child"; rc=$?
    [ -n "$signalled" ] || break   # else wait was cut short by the signal: the command still runs
  done
  trap - INT TERM HUP
  stop_witness
  wait_for_guests
  # Die of Ctrl-C as the command did, so a calling script stops too instead of going on.
  if [ "$fatal" = INT ] && [ "$rc" -eq 130 ]; then kill -INT $$; fi
  exit "$rc"
}

if register || { under_lock && lead; }; then
  enough_memory || say "warning: $(available_mb) MB available, $MIN_FREE_MB wanted; already under the lock, so not waiting"
  run "$@"
fi

[ -e "$LOCK" ] || : >>"$LOCK" || exit 73
[ "$MIN_FREE_MB" -eq 0 ] || [ -n "$(available_mb)" ] || say "warning: no MemAvailable in $MEMINFO: no memory check"

said=""
# One line per reason to wait, not one per try.
announce() { [ "$said" = "$1" ] || say "waiting for $2, at most $(left_secs) s more"; said="$1"; }
give_up() {
  drop_lock
  say "gave up after $WAIT_SECS s waiting for the $1, NOT RUN: $command_name"
  say "lock $LOCK held by: $(holders)"
  say "memory available: $(available_mb) MB, needed: $MIN_FREE_MB MB. Try again later, or raise HEAVY_WAIT_SECS."
  exit 75
}
command_name="$1"

# Is the lock ours for real? If the file was replaced meanwhile, our lock is on the old one.
lock_valid() { [ "/proc/$$/fd/$lock_fd" -ef "$LOCK" ]; }

# For holders() of those who wait: "gradlew" or "emulator-mic.sh" says more than "bash", and the time.
sign_lock() {
  { echo "${command_name##*/}" > "/proc/$$/comm"; echo "$$:$(stat_field $$ 20) $(date +%s)" > "$LOCK"; } 2>/dev/null
}

# With the lock: is there enough memory, at once or within the grace? Never past the longest wait.
memory_within_grace() {
  local grace=$(( MEM_GRACE_SECS * 100 )) total end rest
  enough_memory && return 0
  total="$(left)"; [ "$grace" -le "$total" ] || grace="$total"
  [ "$grace" -gt 0 ] || return 1
  say "got the lock, but only $(available_mb) MB available, $MIN_FREE_MB needed: keeping the lock for at most $(( (grace + 99) / 100 )) s, so as not to lose the turn"
  end=$(( $(now) + grace ))
  while rest=$(( end - $(now) )); [ "$rest" -gt 0 ]; do
    pause "$rest"
    enough_memory && return 0
  done
  say "still only $(available_mb) MB available: giving the lock back"
  return 1
}

queue_for_lock() {
  flock -n "$lock_fd" && return 0
  announce lock "the lock $LOCK held by $(holders)"
  queue -w "$(left_secs)" "$lock_fd"
}

while :; do
  if ! enough_memory; then
    [ "$(left)" -gt 0 ] || give_up memory
    announce memory "memory ($(available_mb) MB available, $MIN_FREE_MB needed; lock held by $(holders))"
    pause "$(left)"
    continue
  fi
  exec {lock_fd}<"$LOCK" || exit 73
  queue_for_lock
  case $? in
    0) ;;
    1) give_up lock ;;
    *) say "flock failed on $LOCK, NOT RUN: $command_name"; exit 73 ;;
  esac
  # Looked at twice: the file may be replaced during the wait for the lock, or for memory.
  if lock_valid; then
    sign_lock
    if memory_within_grace && lock_valid; then break; fi
  fi
  drop_lock
  [ -e "$LOCK" ] || : >>"$LOCK" || exit 73
done
[ -z "$said" ] || say "waited $(( ($(now) - started) / 100 )) s, running $command_name"

lead
# Last look at the clock, right before the start. 0 s has no deadline to miss: it tries once.
[ "$WAIT_SECS" -eq 0 ] || [ "$(left)" -gt 0 ] || give_up "${said:-lock}"
run "$@"
