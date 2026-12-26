#!/usr/bin/env bash
# Run one heavy command (Gradle build, emulator session) at a time on a shared machine:
# take the machine's lock, wait for enough free memory, run the command, give its exit code back.
#
#   scripts/heavy.sh ./gradlew assembleLibreDebug
#
#   HEAVY_LOCK_FILE     lock file, default /tmp/dictus-gradle.lock. It is a plain flock on that file,
#                       so `flock /tmp/dictus-gradle.lock <command>` and this script exclude each other.
#   HEAVY_MIN_FREE_MB   MemAvailable needed to start, default 4096: a debug build here is a 2 GB Gradle
#                       heap, a Kotlin daemon and clang. 0 turns the memory check off.
#   HEAVY_WAIT_SECS     longest wait in all, lock and memory together, default 1800. 0 tries once.
#
# Exit code: the command's own. 75 = the wait ran out, the command was NOT run (75 is EX_TEMPFAIL:
# try again later). 64 = wrong usage. 73 = the lock file cannot be used.
#
# - The lock is never held while waiting for memory: release, wait, queue again.
# - Called under the lock already (by this script, `flock`, or `exec 9>lock; flock 9`), it runs the
#   command at once. It asks the kernel which process holds the lock, so a stale marker proves nothing.
# - The command does not inherit the lock's descriptor: a daemon it leaves behind (adb, qemu) cannot
#   keep the lock. So the lock covers the command, not what it leaves in the background.
# - INT, TERM and HUP reach the command. Nothing else is ever killed; the lock file is never deleted.
# - Without flock or /proc (macOS, Windows) there is no guard: one warning, then the command runs.
set -u

LOCK="${HEAVY_LOCK_FILE:-/tmp/dictus-gradle.lock}"
MIN_FREE_MB="${HEAVY_MIN_FREE_MB:-4096}"
WAIT_SECS="${HEAVY_WAIT_SECS:-1800}"
MEMINFO="${HEAVY_MEMINFO_FILE:-/proc/meminfo}"   # replaced by the tests only
MEM_POLL_SECS=2

say() { echo "heavy.sh: $*" >&2; }

if [ $# -eq 0 ]; then
  say "usage: scripts/heavy.sh <command> [arguments...] (settings: see the top of the script)"; exit 64
fi
for setting in "HEAVY_MIN_FREE_MB=$MIN_FREE_MB" "HEAVY_WAIT_SECS=$WAIT_SECS"; do
  case "${setting#*=}" in ''|*[!0-9]*) say "$setting is not a whole number"; exit 64 ;; esac
done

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

# Fields after "pid (comm) ", as comm may hold spaces: 2 = parent, 3 = process group,
# 6 = foreground group of the terminal, 20 = start time.
stat_field() {
  local line
  line="$(cat "/proc/$1/stat" 2>/dev/null)" || return 1
  echo "${line##*) }" | cut -d' ' -f"$2"
}

# The marker (pid:start time of the heavy.sh that holds the lock) covers a process whose parents no
# longer lead to it, such as a task of a Gradle daemon. It only says where to look.
holder=""
under_lock() {
  local marker="${HEAVY_LOCK_HOLDER:-}"
  holder="$$"
  while [ -n "$holder" ] && [ "$holder" -gt 1 ]; do
    holds_lock "$holder" && return 0
    holder="$(stat_field "$holder" 2)"
  done
  holder="${marker%%:*}"
  case "$holder" in ''|*[!0-9]*) return 1 ;; esac
  [ "$(stat_field "$holder" 20)" = "${marker#*:}" ] && holds_lock "$holder"
}

# pid, name and folder only: a full command line may hold a secret.
holders() {
  local dir pid out=""
  for dir in /proc/[0-9]*; do
    pid="${dir#/proc/}"
    holds_lock "$pid" && out="$out${out:+, }$(cat "$dir/comm" 2>/dev/null) (pid $pid, in $(readlink "$dir/cwd" 2>/dev/null))"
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

# Run the command as a child, so that this process keeps the lock and passes signals on.
run() {
  local child rc signalled="" fatal=""
  forward() {
    signalled=1; [ "$1" != INT ] || fatal=INT
    # Ctrl-C in a terminal already went to the whole foreground group, the command included.
    [ "$1" = INT ] && [ "$(stat_field $$ 3)" = "$(stat_field $$ 6)" ] || kill -"$1" "$child" 2>/dev/null
  }
  export HEAVY_LOCK_HOLDER="$holder:$(stat_field "$holder" 20)"
  # A signal that lands before the command exists is remembered, not lost.
  local early="" sig
  trap 'early=INT' INT; trap 'early=TERM' TERM; trap 'early=HUP' HUP
  (
    trap - INT QUIT TERM HUP
    [ -z "$lock_fd" ] || exec {lock_fd}<&-
    for fd in "/proc/$BASHPID/fd"/*; do
      # Also the descriptor a `flock` parent handed down: it would outlive that parent.
      if [ "$fd" -ef "$LOCK" ]; then fd="${fd##*/}"; exec {fd}<&-; fi
    done
    exec -- "$@"
  ) <&0 &
  child=$!
  for sig in INT TERM HUP; do trap "forward $sig" "$sig"; done
  [ -z "$early" ] || forward "$early"
  while :; do
    signalled=""
    wait "$child"; rc=$?
    [ -n "$signalled" ] || break   # else wait was cut short by the signal: the command still runs
  done
  # Die of Ctrl-C as the command did, so a calling script stops too instead of going on.
  if [ "$fatal" = INT ] && [ "$rc" -eq 130 ]; then trap - INT; kill -INT $$; fi
  exit "$rc"
}

if under_lock; then
  enough_memory || say "warning: $(available_mb) MB available, $MIN_FREE_MB wanted; already under the lock, so not waiting"
  run "$@"
fi

[ -e "$LOCK" ] || : >>"$LOCK" || exit 73
[ "$MIN_FREE_MB" -eq 0 ] || [ -n "$(available_mb)" ] || say "warning: no MemAvailable in $MEMINFO: no memory check"

started=$SECONDS
said=""
left() { local l=$(( WAIT_SECS - (SECONDS - started) )); echo $(( l > 0 ? l : 0 )); }
# One line per reason to wait, not one per try.
announce() { [ "$said" = "$1" ] || say "waiting for $2, at most $(left) s more"; said="$1"; }
give_up() {
  drop_lock
  say "gave up after $WAIT_SECS s waiting for the $1, NOT RUN: $command_name"
  say "lock $LOCK held by: $(holders)"
  say "memory available: $(available_mb) MB, needed: $MIN_FREE_MB MB. Try again later, or raise HEAVY_WAIT_SECS."
  exit 75
}
command_name="$1"

# Queue on the lock in a child, so that a signal ends the wait at once and leaves nobody queued.
queue_for_lock() {
  local queued sig rc
  flock -n "$lock_fd" && return 0
  announce lock "the lock $LOCK held by $(holders)"
  flock -w "$(left)" "$lock_fd" &
  queued=$!
  for sig in INT TERM HUP; do trap "kill $queued 2>/dev/null; trap - $sig; kill -$sig $$" "$sig"; done
  wait "$queued"; rc=$?
  trap - INT TERM HUP
  return "$rc"
}

while :; do
  if ! enough_memory; then
    [ "$(left)" -gt 0 ] || give_up memory
    announce memory "memory ($(available_mb) MB available, $MIN_FREE_MB needed)"
    sleep "$MEM_POLL_SECS"
    continue
  fi
  exec {lock_fd}<"$LOCK" || exit 73
  queue_for_lock
  case $? in
    0) ;;
    1) give_up lock ;;
    *) say "flock failed on $LOCK, NOT RUN: $command_name"; exit 73 ;;
  esac
  # Memory may have gone during the wait. The file may have been replaced: then the lock is void.
  if enough_memory && [ "/proc/$$/fd/$lock_fd" -ef "$LOCK" ]; then break; fi
  drop_lock
  [ -e "$LOCK" ] || : >>"$LOCK" || exit 73
done
[ -z "$said" ] || say "waited $((SECONDS - started)) s, running $command_name"

holder="$$"
run "$@"
