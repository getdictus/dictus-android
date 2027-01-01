#!/usr/bin/env bash
# Android emulator with a virtual microphone fed from a WAV file, under the machine lock
# (scripts/heavy.sh: no build of any project runs beside it), then the emulator lock.
#   emulator-mic.sh build            ./gradlew assembleLibreDebug $DICTUS_EMULATOR_GRADLE_PROP (x86_64
#                                    libs), then ./gradlew --stop, under scripts/heavy.sh; refused
#                                    while an emulator runs
#   emulator-mic.sh start [N]        take both locks, create the PipeWire virtual mic N
#                                    (sink dictus_feed_N -> source dictus_mic_N), boot the AVD
#                                    on it, wait for boot_completed, print the serial. Never
#                                    under heavy.sh or flock: it is refused there
#   emulator-mic.sh install [N]      adb install -r the debug APK, make Dictus the IME, grant the mic
#   emulator-mic.sh play <wav> [N]   play a WAV into dictus_feed_N (blocking); the AVD hears it
#   emulator-mic.sh stop [N] [--force]
#                                    have Android write its files to disk (adb shell sync, 10 s at
#                                    most; if it fails, a warning, and stop goes on), kill the
#                                    emulator and the virtual mic, release both locks; cancel a
#                                    start of this session that still waits (safe twice, safe when
#                                    nothing runs); refused while another session holds the
#                                    emulator lock, unless --force
#   emulator-mic.sh status           lock owner, then per instance: pids, serial, PipeWire nodes
# N defaults to 1; the serial is emulator-<5552+2N> (N=1 -> emulator-5554). One emulator at a
# time on this machine (12 GB): start waits for enough memory and for the machine lock (heavy.sh
# says who holds it and since when). If a qemu-system that is not ours still runs then, or another
# session holds the emulator lock, it gives the machine lock back, looks every 2 s, and queues again
# when they are gone or as soon as someone else takes the machine lock. A Gradle daemon does not
# stop it: under the lock it is idle, and the free memory was counted with it there. Up to 90 min in
# all, holding neither lock while it waits (but heavy.sh keeps the machine lock up to 60 s when
# memory is short at its turn): run start in the background. An
# emulator lock older than 45 min with no qemu-system and no pw-loopback running is stale: lock.sh
# acquire removes it under the lock's flock and says so.
#
# A session lasts DICTUS_EMU_MAX_MIN minutes at most, from the start of the emulator: then it stops
# its emulator (after the same sync as `stop`) and its virtual mic and gives back the emulator lock,
# then the machine lock. The next helper command of that checkout says "session ended after N min" and
# why.
#
# How the machine lock is held: heavy.sh runs `emulator-mic.sh session`, the parent of the emulator,
# which ends when the emulator has ended, whatever ended it; it then removes the virtual mic and the
# emulator lock, and the kernel frees the machine lock with heavy.sh. Only heavy.sh has the lock's
# descriptor: no child of the emulator (netsimd, crashpad, adb) can keep it. If heavy.sh or the
# session is killed alone, the kernel sends TERM to the emulator (pdeathsig), so that it does not
# go on without the lock. If start dies before the end of the boot, the session stops the emulator.
# Overrides: DICTUS_AVD (dictus_api35), DICTUS_EMU_MEMORY (2048), DICTUS_EMU_MAX_MIN (30, at
# most 120), DICTUS_EMU_WAIT_MIN (90, 0 = refuse at once), DICTUS_EMU_STALE_MIN (45), DICTUS_EMU_BOOT_TIMEOUT (300 s).
set -euo pipefail
H="$(cd "$(dirname "$0")" && pwd)"
export DICTUS_LOCK_NAME=emulator
source "$H/env.sh"
EMULATOR_BIN="$ANDROID_HOME/emulator/emulator"
AVD="${DICTUS_AVD:-dictus_api35}"
STATE_ROOT="$DICTUS_PROOFS/emulator-mic"
# Match process names, not whole command lines: a shell whose command line merely mentions
# "qemu-system" (an agent's own pgrep) must not count as a running emulator. Prints pid and name
# only (-l): a command line may hold a secret.
running_emulators() { pgrep -l '^qemu-system' || true; }
running_gradle() { pgrep -lf '^[^ ]*java .*GradleDaemon' | sed 's/$/ (Gradle daemon)/' || true; }
# What sent start away from the machine lock. Only lock.sh can tell that the emulator lock is stale,
# so that lock alone keeps start waiting for a minute ($next_try), then it is tried again.
next_try=0
busy_machine() {
  local others; others="$(running_emulators)"
  [ -z "$others" ] || echo "$others"
  [ ! -d "$DICTUS_LOCK" ] || lock_is_mine || { [ -z "$others" ] && [ "$SECONDS" -ge "$next_try" ]; } \
    || echo "emulator lock held by: $(lock_owner_line)"
}
running_loopbacks() { pgrep -lx pw-loopback || true; }
WAIT_MIN="${DICTUS_EMU_WAIT_MIN:-90}"; POLL_SEC=2; STALE_MIN="${DICTUS_EMU_STALE_MIN:-45}"

# Longest session, in minutes from the start of the emulator. Why 30: SKILL.md, "The emulator lock".
MAX_MIN="${DICTUS_EMU_MAX_MIN:-30}"; MAX_MIN_BOUND=120
ENDED="$DICTUS_SESSION_DIR/emulator-ended"   # why this session's last emulator ended, if nobody asked

cmd="${1:-status}"
holder=""   # start only: pid of its heavy.sh
die() { echo "error: $*" >&2; exit 1; }
instance() {
  local n="${1:-1}"
  [[ "$n" =~ ^[1-9]$ ]] || die "instance N must be 1..9, got '$n'"
  N="$n"; PORT=$((5552 + 2 * N)); SERIAL="emulator-$PORT"
  FEED="dictus_feed_$N"; MIC="dictus_mic_$N"; SPK="dictus_spk_$N"; STATE="$STATE_ROOT/$N"
  STARTING="$DICTUS_SESSION_DIR/emulator-start-$N"   # .<pid> of each start of this session until it is up
}
# pid from a state file, only if it is alive and still runs the expected command.
live_pid() {
  local file="$1" pattern="$2" pid
  pid="$(cat "$file" 2>/dev/null || true)"
  [ -n "$pid" ] && kill -0 "$pid" 2>/dev/null && tr '\0' ' ' < "/proc/$pid/cmdline" 2>/dev/null | grep -- "$pattern" >/dev/null && echo "$pid"
  return 0
}
# "session ended after N min: why; " when this session's emulator ended without `stop`, else nothing.
ended_note() { sed 's/$/; /' "$ENDED" 2>/dev/null | tr -d '\n' || true; }
# After the end of our session, the same port and nodes may belong to another session.
need_session() { lock_is_mine || die "$(ended_note)no emulator of this session (emulator lock: $("$H/lock.sh" status)): start $N first"; }
# Is pid $1 running? A zombie, which nobody has reaped yet, is not.
running() { grep -qs ') [^ZX] ' "/proc/$1/stat"; }
# Send signal $1 to the pid in file $2, only if it still runs $3: the pid may be someone else's by now.
signal_live() { local pid; pid="$(live_pid "$2" "$3")"; [ -z "$pid" ] || kill "-$1" "$pid" 2>/dev/null || true; }
# grep without -q in pipes: under pipefail an early grep exit fails the pipeline (SIGPIPE).
node_exists() { pw-cli ls Node 2>/dev/null | grep "node.name = \"$1\"" >/dev/null; }
# adb to this instance, at most $1 seconds: a stalled adb must not keep the emulator lock.
# --foreground: only this adb client is signalled, never the shared adb server it may have started.
adb_within() { local secs="$1"; shift; timeout --foreground -k 2 "$secs" adb -s "$SERIAL" "$@"; }
booted() {
  local answer
  answer="$(adb_within "${1:-10}" shell getprop sys.boot_completed 2>/dev/null)" || return 1
  [ "${answer%$'\r'}" = 1 ]
}
# The end of the emulator is a power cut for Android: what it has not written to disk yet (an app just
# installed, a file just copied) can be gone or empty at the next boot. An emulator that never came up
# (no serial file) has nothing to keep. A failure here never keeps stop from going on.
sync_guest() {
  [ -s "$STATE/serial" ] || return 0
  if adb_within 10 shell sync > /dev/null 2>&1 < /dev/null; then return 0; fi
  local warning="warn: 'adb shell sync' failed or took more than 10 s: files written just before the stop may be lost"
  echo "$warning" >&2
  # In a session that goes to session.log only. Leave it for who reads on: the next helper command when
  # nobody asked for the end, else the `stop` that waits for this holder.
  if [ -n "${SESSION:-}" ]; then
    if [ -n "$reason" ]; then echo "$warning" >> "$ENDED"; else echo "$warning" > "$STATE/unsynced.$PPID"; fi
  fi || true
}
# Look every second until the emulator has booted: 0 booted, 1 at the time limit, 2 emulator gone.
# Looks before it gives up, so a boot that ends during the last pause counts.
wait_booted() {
  local limit="${DICTUS_EMU_BOOT_TIMEOUT:-300}" begun=$SECONDS left
  while :; do
    left=$((limit - (SECONDS - begun)))
    # Our session is gone: what answers on this port now is another session's emulator.
    [ -z "$holder" ] || running "$holder" || return 2
    if booted "$((left < 1 ? 1 : left < 10 ? left : 10))"; then return 0; fi
    [ -n "$(live_pid "$STATE/emulator.pid" qemu-system)" ] || return 2
    [ "$left" -gt 0 ] || return 1
    sleep 1
  done
}
# 0 when an instance other than N runs (state dirs are per machine); its number in OTHER.
other_instances_running() {
  local d; OTHER=""
  for d in "$STATE_ROOT"/*/; do
    [ -d "$d" ] || continue
    [ "$(basename "$d")" = "$N" ] && continue
    [ -n "$(live_pid "$d/emulator.pid" qemu-system)$(live_pid "$d/loopback.pid" pw-loopback)$(live_pid "$d/speaker.pid" pw-loopback)" ] && { OTHER="$(basename "$d")"; return 0; }
  done
  return 1
}

# Does anyone hold the machine lock? Reads the kernel's list: a try with `flock -n` could make another
# session's try fail.
machine_taken() {
  local file; file="$(stat -L -c '%Hd %Ld %i' "${HEAVY_LOCK_FILE:-/tmp/dictus-gradle.lock}" 2>/dev/null)" || return 1
  # shellcheck disable=SC2086  # three numbers
  grep -qE "^[0-9]+: FLOCK .* $(printf '%02x:%02x:%d' $file) " /proc/locks
}
# Wait (until $deadline) for a machine without foreign emulator or taken emulator lock, without any
# lock. Back to the queue as soon as someone else has the machine lock: what runs then is theirs, and
# those who queue would all go first. Looks every POLL_SEC, prints only when what it waits for changes.
wait_machine_idle() {
  local busy said=""
  while busy="$(busy_machine)"; [ -n "$busy" ]; do
    if machine_taken; then echo "someone took the machine lock: queueing again"; return 0; fi
    [ "$SECONDS" -lt "$deadline" ] || die "$gave_up: $(echo "$busy" | cut -c1-160)"
    if [ "$busy" != "$said" ]; then
      echo "busy (another emulator runs, or the emulator lock is taken), waiting:"; echo "$busy" | cut -c1-160
      said="$busy"
    fi
    sleep "$POLL_SEC"
  done
}
# Does a process above this one have the machine lock open (heavy.sh, `flock`)?
under_machine_lock() {
  local pid=$$ fd
  while [ "${pid:-0}" -gt 1 ]; do
    for fd in "/proc/$pid/fd"/*; do [ "$fd" -ef "${HEAVY_LOCK_FILE:-/tmp/dictus-gradle.lock}" ] && return 0; done
    pid="$(ps -o ppid= -p "$pid" | tr -d ' ')"
  done
  return 1
}

build() {
  if [ -n "$(running_emulators)" ]; then die "an emulator runs: stop it before building (12 GB RAM)"; fi
  echo "building: ./gradlew assembleLibreDebug $DICTUS_EMULATOR_GRADLE_PROP"
  # One lock for both, so that --stop cannot stop another session's build. Already under it: runs at once.
  (cd "$REPO_ROOT"; scripts/heavy.sh bash -c 'rc=0; ./gradlew assembleLibreDebug "$1" || rc=$?; ./gradlew --stop || true; exit "$rc"' build "$DICTUS_EMULATOR_GRADLE_PROP")
  echo "BUILT $DICTUS_APK"
}

install_apk() {
  instance "${1:-1}"
  need_session
  booted || die "$(ended_note)$SERIAL is not booted: start $N first"
  [ -f "$DICTUS_APK" ] || die "no APK at $DICTUS_APK: run 'emulator-mic.sh build' first"
  unzip -l "$DICTUS_APK" | grep 'lib/x86_64/' >/dev/null || die "$DICTUS_APK has no lib/x86_64: build it with 'emulator-mic.sh build'"
  # The session may have ended since, and the serial be another session's: look again before each step.
  need_session
  adb -s "$SERIAL" install -r "$DICTUS_APK"
  need_session
  adb -s "$SERIAL" shell pm grant "$DICTUS_PKG" android.permission.RECORD_AUDIO
  adb -s "$SERIAL" shell ime enable "$DICTUS_IME" >/dev/null
  adb -s "$SERIAL" shell ime set "$DICTUS_IME" >/dev/null
  echo "INSTALLED on $SERIAL: $(adb -s "$SERIAL" shell dumpsys package "$DICTUS_PKG" | grep -m1 versionName | tr -d ' \r'), IME $DICTUS_IME"
}

undo_start() {
  echo "start failed: undoing" >&2
  if [ -n "$holder" ]; then
    kill -TERM "$holder" 2>/dev/null || true
    # Not `wait`: after a signal bash no longer takes a process substitution for its child.
    for _ in $(seq 1 450); do running "$holder" || break; sleep 0.2; done
  fi
  rm -f "$STARTING.$$"
}
# End the starts of this session for instance N that are not up yet, in the queue or later: each undoes
# itself. 0 when there was one.
cancel_starts() {
  local file pid found=1
  for file in "$STARTING".*; do
    pid="$(live_pid "$file" "emulator-mic.sh start")"
    if [ -n "$pid" ]; then
      found=0; echo "start $N was not up yet (pid $pid): cancelling it"
      kill -TERM "$pid" 2>/dev/null || true
      for _ in $(seq 1 190); do running "$pid" || break; sleep 0.5; done
      if running "$pid"; then die "start $N (pid $pid) is still there after 95 s, run stop again"; fi
    fi
    rm -f "$file"
  done
  return "$found"
}

# `emulator-mic.sh session N <pid of start>`, run by heavy.sh for start only: the parent of the
# emulator and of the virtual mic. The machine lock is held for as long as it runs.
watcher="" reason="" launched=0
AGAIN=99   # exit code: something else has the machine; start waits without the lock, then queues again
session() {
  instance "$1"
  local start_pid="$2" busy qpid="" left result=0
  busy="$(running_emulators)"
  [ -z "$busy" ] || { echo "not ours, giving the machine lock back: $(echo "$busy" | cut -c1-160)"; exit "$AGAIN"; }
  busy="$(running_gradle)"
  [ -z "$busy" ] || echo "note: left idle by a build: $(echo "$busy" | paste -sd, | cut -c1-160)"
  trap 'running "$PPID" || reason="its heavy.sh was killed, and the machine lock with it"; exit 143' TERM INT HUP
  trap 'end_session' EXIT
  # Never wait for the emulator lock while holding the machine lock: its owner may want this one.
  local taken=1 answer
  answer="$(DICTUS_LOCK_STALE_MIN="$STALE_MIN" DICTUS_LOCK_WAIT_MIN=0 "$H/lock.sh" acquire "emulator-mic $N" 2>&1)" || taken=0
  echo "$answer"
  if [ "$taken" = 0 ]; then
    case "$answer" in *"LOCK ERROR"*) exit 1 ;; *) exit "$AGAIN" ;; esac
  fi
  echo "$PPID" > "$STATE/holder.pid"
  rm -f "$ENDED" "$STATE/serial"   # start writes it once the emulator is up
  ( while running "$start_pid"; do sleep 1; done; [ -e "$STATE/serial" ] || kill -TERM $$ ) > /dev/null 2>&1 < /dev/null &
  watcher=$!

  if [ -z "$(live_pid "$STATE/loopback.pid" pw-loopback)" ]; then
    node_exists "$FEED" && die "PipeWire node $FEED exists but is not ours (no live pid in $STATE); remove it first"
    # Capture side = a sink apps can play into; playback side = a source the emulator records.
    setsid setpriv --pdeathsig TERM pw-loopback -n "dictus-virtual-mic-$N" \
      --capture-props="media.class=Audio/Sink node.name=$FEED node.description=Dictus-feed-$N audio.position=[MONO]" \
      --playback-props="media.class=Audio/Source node.name=$MIC node.description=Dictus-mic-$N audio.position=[MONO]" \
      > "$STATE/loopback.log" 2>&1 < /dev/null &
    echo $! > "$STATE/loopback.pid"
    for _ in $(seq 1 20); do node_exists "$MIC" && node_exists "$FEED" && break; sleep 0.25; done
    node_exists "$MIC" && node_exists "$FEED" || die "virtual mic nodes did not appear (see $STATE/loopback.log)"
    echo "virtual mic: $FEED -> $MIC (pw-loopback pid $(cat "$STATE/loopback.pid"))"
  fi
  # The guest's speaker: a sink linked to nothing, so its sounds (key clicks...) are dropped
  # instead of reaching the default sink, which may be dictus_feed_N, i.e. the guest's own mic.
  if [ -z "$(live_pid "$STATE/speaker.pid" pw-loopback)" ]; then
    setsid setpriv --pdeathsig TERM pw-loopback -n "dictus-virtual-speaker-$N" \
      --capture-props="media.class=Audio/Sink node.name=$SPK node.description=Dictus-speaker-$N audio.position=[MONO]" \
      --playback-props="node.autoconnect=false node.name=${SPK}_drop audio.position=[MONO]" \
      > "$STATE/speaker.log" 2>&1 < /dev/null &
    echo $! > "$STATE/speaker.pid"
    for _ in $(seq 1 20); do node_exists "$SPK" && break; sleep 0.25; done
    node_exists "$SPK" || die "virtual speaker $SPK did not appear (see $STATE/speaker.log)"
  fi

  launched=$SECONDS
  # Not -no-window: it selects qemu-system-*-headless, whose PulseAudio driver is a stub
  # (emulator 37.1.11: "Could not init `pa' audio driver", the guest records silence). The Qt
  # binary links libpulse; -qt-hide-window with Qt's offscreen platform keeps it windowless.
  PULSE_SOURCE="$MIC" PULSE_SINK="$SPK" QEMU_PA_SOURCE="$MIC" QEMU_PA_SINK="$SPK" QT_QPA_PLATFORM=offscreen setsid setpriv --pdeathsig TERM "$EMULATOR_BIN" -avd "$AVD" -port "$PORT" \
    -memory "${DICTUS_EMU_MEMORY:-2048}" -qt-hide-window -no-snapshot-save -no-boot-anim \
    -gpu swiftshader_indirect -allow-host-audio -grpc "$((PORT + 3000))" -grpc-use-token \
    > "$STATE/emulator.log" 2>&1 < /dev/null &
  echo $! > "$STATE/emulator.pid"
  # The launcher may hand over to a qemu-system process: record that one (it carries our -port).
  for _ in $(seq 1 40); do
    qpid="$(pgrep -f "^[^ ]*qemu-system[^ ]* .*-port $PORT( |\$)" | head -1 || true)"
    [ -n "$qpid" ] && break; sleep 0.5
  done
  [ -n "$qpid" ] || die "no qemu-system process for port $PORT (see $STATE/emulator.log)"
  echo "$qpid" > "$STATE/emulator.pid"
  left=$((MAX_MIN * 60 - (SECONDS - launched)))
  echo "session limit: $MAX_MIN min, until $(date -d "+$left sec" +%H:%M) (DICTUS_EMU_MAX_MIN): the emulator is stopped then"
  echo "emulator: avd=$AVD serial=$SERIAL pid=$(cat "$STATE/emulator.pid") source=$MIC sink=$SPK (log $STATE/emulator.log)"

  # Nobody reads our output from here on.
  exec > "$STATE/session.log" 2>&1
  # Ends with the emulator, at the limit, or when it is killed itself: the session ends in every case.
  timeout "$left" tail --pid="$qpid" -f /dev/null &
  wait $! || result=$?
  case "$result" in
    0) reason="the emulator ended by itself (see $STATE/emulator.log)" ;;
    124) reason="limit of $MAX_MIN min reached (DICTUS_EMU_MAX_MIN, at most $MAX_MIN_BOUND), emulator stopped" ;;
    *) reason="the process that watches its time was killed, emulator stopped" ;;
  esac
}
end_session() {
  trap : TERM INT HUP   # not '': the children would ignore them too
  trap - EXIT
  exec >> "$STATE/session.log" 2>&1
  [ -z "$watcher" ] || kill "$watcher" 2>/dev/null || true
  if [ -n "$reason" ]; then
    echo "session ended after $(((SECONDS - launched) / 60)) min: $reason, $(date '+%F %H:%M')" | tee "$ENDED" || true
  fi
  (SESSION=1; stop "$N") || true
  # KILL did not end it: keep the machine lock for a last minute, not without end.
  for _ in $(seq 1 60); do [ -n "$(live_pid "$STATE/emulator.pid" qemu-system)" ] || break; sleep 1; done
}

start() {
  instance "${1:-1}"
  command -v pw-loopback >/dev/null && command -v pw-cli >/dev/null || die "pw-loopback/pw-cli missing (PipeWire)"
  [ -x "$EMULATOR_BIN" ] || die "no emulator at $EMULATOR_BIN"
  "$EMULATOR_BIN" -list-avds 2>/dev/null | grep -x "$AVD" >/dev/null || die "no AVD named $AVD"
  grep -qx 'hw.audioInput *= *yes' "$HOME/.android/avd/$AVD.avd/config.ini" \
    || echo "warn: $AVD has no 'hw.audioInput = yes' in config.ini: Android may not see a microphone" >&2

  # Already up (idempotent start): print the serial and leave everything as it is.
  # A slow adb is asked again: waiting for the machine would be waiting for our own emulator to stop.
  if lock_is_mine && [ -n "$(live_pid "$STATE/emulator.pid" qemu-system)" ]; then
    wait_booted || die "instance $N runs but does not answer as booted: run 'emulator-mic.sh stop $N', then start again"
    echo "already running: serial=$SERIAL mic=$MIC feed=$FEED"; echo "SERIAL $SERIAL"; return 0
  fi
  if other_instances_running; then
    die "instance $OTHER already runs (emulator lock: [$(lock_owner_line)]); one emulator at a time"
  fi

  # Under the lock of a command above, the emulator would outlive that command and its lock, and the
  # builds of that command would run beside it.
  if under_machine_lock; then
    die "start takes the machine lock itself: call it outside scripts/heavy.sh and flock, after the build has ended"
  fi

  [[ "$MAX_MIN" =~ ^[1-9][0-9]{0,2}$ ]] && [ "$MAX_MIN" -le "$MAX_MIN_BOUND" ] \
    || die "DICTUS_EMU_MAX_MIN must be 1..$MAX_MIN_BOUND minutes, got '$MAX_MIN'"

  local deadline=$((SECONDS + WAIT_MIN * 60)) left line up="" again="" result
  local gave_up="machine still busy after $WAIT_MIN min, no emulator started. Try again later, or raise DICTUS_EMU_WAIT_MIN"
  mkdir -p "$STATE" "$DICTUS_SESSION_DIR"
  # From here a failure undoes this start (emulator, virtual mic, both locks): nothing is left half up.
  trap 'undo_start' EXIT
  echo $$ > "$STARTING.$$"
  while [ -z "$up" ]; do
    left=$((deadline - SECONDS))
    # 0 makes heavy.sh try at once: for the first turn only, with DICTUS_EMU_WAIT_MIN=0.
    [ "$left" -gt 0 ] || [ -z "$again" ] || die "$gave_up"
    # setsid: a Ctrl-C or the end of this terminal does not reach it, only undo_start does.
    exec 3< <(exec env -u HEAVY_LOCK_HOLDER HEAVY_WAIT_SECS=$((left > 0 ? left : 0)) setsid \
      "$REPO_ROOT/scripts/heavy.sh" "$H/emulator-mic.sh" session "$N" "$$" 2>&1 < /dev/null)
    holder=$!
    while IFS= read -r line <&3; do
      echo "$line"
      case "$line" in "emulator: avd="*) up=1; break ;; esac
    done
    exec 3<&-
    if [ -z "$up" ]; then
      result=0; wait "$holder" || result=$?; holder=""
      [ "$result" != 75 ] || die "$gave_up (see above)"   # heavy.sh: the wait ran out
      [ "$result" = "$AGAIN" ] || die "the emulator did not start (exit $result, see above)"
      next_try=$((SECONDS + 60))
      wait_machine_idle
      again=1
    fi
  done

  local boot_start=$SECONDS; result=0
  wait_booted || result=$?
  [ "$result" != 1 ] || die "no boot_completed after ${DICTUS_EMU_BOOT_TIMEOUT:-300}s"
  [ "$result" != 2 ] || die "emulator exited during boot (see $STATE/emulator.log)"
  if grep -F "Could not init \`pa' audio driver" "$STATE/emulator.log" >/dev/null; then
    die "the emulator has no PulseAudio input, the virtual mic would be silent (see $STATE/emulator.log)"
  fi
  # -allow-host-audio alone still hands the guest zeroes: switch the host microphone on.
  [ "$(adb_within 10 emu avd hostmicon 2>/dev/null | tr -d '\r' | sed -n 1p)" = OK ] \
    || die "'adb emu avd hostmicon' failed: the guest would record silence"
  echo "$SERIAL" > "$STATE/serial"
  trap - EXIT
  rm -f "$STARTING.$$"
  echo "booted in ~$((SECONDS - boot_start))s"
  echo "SERIAL $SERIAL"
}

play() {
  local wav="${1:-}"; instance "${2:-1}"
  [ -f "$wav" ] || die "no WAV file '$wav'"
  need_session
  node_exists "$FEED" || die "$(ended_note)no PipeWire node $FEED: run 'emulator-mic.sh start $N' first"
  sleep 0.3   # lead-in: let the recorder settle before the first word
  need_session
  echo "playing $wav -> $FEED"
  pw-play --target "$FEED" "$wav"
  echo "PLAYED $(basename "$wav")"
}

# The end of stop: give the emulator lock back, unless another instance needs it. Only the lock that
# stop saw ($token): this checkout may have taken it again since, for its next session.
stopped() {
  if other_instances_running; then
    echo "emulator lock kept: instance $OTHER still runs"
  elif [ -z "$token" ]; then
    echo "LOCK already free"
  else
    "$H/lock.sh" release "$token" || true
  fi
  echo "STOPPED $N"
}
stop() {
  instance "${1:-1}"
  local force="${2:-}" pid token running_now cancelled=""
  if [ -z "${SESSION:-}" ] && cancel_starts; then cancelled=1; fi
  # What runs is read before whose it is: a session that starts in between then owns the lock already,
  # and stop is refused instead of ending it.
  pid="$(live_pid "$STATE/holder.pid" "emulator-mic.sh session")"
  running_now="$pid$(live_pid "$STATE/emulator.pid" qemu-system)$(live_pid "$STATE/loopback.pid" pw-loopback)$(live_pid "$STATE/speaker.pid" pw-loopback)"
  token="$(lock_token)"
  if [ -n "$cancelled" ] && [ "$force" != --force ] && ! lock_is_mine; then echo "STOPPED $N"; return 0; fi
  if [ -d "$DICTUS_LOCK" ] && ! lock_is_mine; then
    [ "$force" = --force ] || die "the emulator lock belongs to another session: [$(lock_owner_line)]. Its emulator is not yours to stop: wait for that session, or, if it is gone, run 'emulator-mic.sh stop $N --force' (if its holder is gone too, the lock stays and lock.sh acquire removes it once stale)"
    echo "warn: --force: stopping instance $N although the emulator lock belongs to [$(lock_owner_line)]" >&2
  fi
  # Nothing ran: leave the state files alone. If our session is just ending, the next one may be
  # writing them.
  if [ -z "${SESSION:-}$running_now" ]; then
    echo "$(ended_note)emulator $N: not running"; echo "virtual mic $N: not running"
    stopped; return 0
  fi
  # A live session does it all itself, by the code below, then gives both locks back. Nothing here
  # reads the state files meanwhile: the next session may already be writing its own.
  if [ -z "${SESSION:-}" ] && [ -n "$pid" ]; then
    kill -TERM "$pid" 2>/dev/null || true
    for _ in $(seq 1 180); do running "$pid" || break; sleep 0.5; done
    if running "$pid"; then die "instance $N is not stopped after 90 s (see $STATE/session.log); its locks are kept, run stop again"; fi
    # Named after the holder that has just ended: never the file of the next session.
    if [ -f "$STATE/unsynced.$pid" ]; then cat "$STATE/unsynced.$pid" >&2; rm -f "$STATE/unsynced.$pid"; fi
    if [ -z "$token" ] || [ "$(lock_token)" != "$token" ]; then
      echo "emulator $SERIAL and virtual mic $MIC stopped, both locks given back"; echo "STOPPED $N"; return 0
    fi
  fi
  pid="$(live_pid "$STATE/emulator.pid" qemu-system)"
  if [ -n "$pid" ]; then
    sync_guest
    # adb failed or stalled: ask the process itself, then give it the same 30 s.
    adb_within 10 emu kill >/dev/null 2>&1 || signal_live TERM "$STATE/emulator.pid" qemu-system
    for _ in $(seq 1 30); do [ -n "$(live_pid "$STATE/emulator.pid" qemu-system)" ] || break; sleep 1; done
    if [ -n "$(live_pid "$STATE/emulator.pid" qemu-system)" ]; then
      signal_live TERM "$STATE/emulator.pid" qemu-system; sleep 2
      signal_live KILL "$STATE/emulator.pid" qemu-system; sleep 1
    fi
    [ -n "$(live_pid "$STATE/emulator.pid" qemu-system)" ] || echo "emulator $SERIAL stopped (pid $pid)"
  else
    echo "$(ended_note)emulator $N: not running"
  fi
  pid="$(live_pid "$STATE/loopback.pid" pw-loopback)"
  if [ -n "$pid" ]; then
    signal_live TERM "$STATE/loopback.pid" pw-loopback
    for _ in $(seq 1 10); do [ -n "$(live_pid "$STATE/loopback.pid" pw-loopback)" ] || break; sleep 0.3; done
    [ -n "$(live_pid "$STATE/loopback.pid" pw-loopback)" ] || echo "virtual mic $MIC removed (pw-loopback pid $pid)"
  else
    echo "virtual mic $N: not running"
  fi
  pid="$(live_pid "$STATE/speaker.pid" pw-loopback)"
  if [ -n "$pid" ]; then
    signal_live TERM "$STATE/speaker.pid" pw-loopback
    for _ in $(seq 1 10); do [ -n "$(live_pid "$STATE/speaker.pid" pw-loopback)" ] || break; sleep 0.3; done
    [ -n "$(live_pid "$STATE/speaker.pid" pw-loopback)" ] || echo "virtual speaker $SPK removed (pw-loopback pid $pid)"
  fi
  # Something survived: keep the pids and the lock, so that a second stop can finish the job.
  pid="$(live_pid "$STATE/emulator.pid" qemu-system) $(live_pid "$STATE/loopback.pid" pw-loopback) $(live_pid "$STATE/speaker.pid" pw-loopback)"
  if [ -n "${pid// /}" ]; then
    echo "error: instance $N is not fully stopped, still running: pid $pid; its state and the lock are kept, run stop again" >&2
    return 1
  fi
  rm -f "$STATE/emulator.pid" "$STATE/loopback.pid" "$STATE/speaker.pid" "$STATE/serial" "$STATE/holder.pid"
  stopped
}

status() {
  echo "emulator lock: $("$H/lock.sh" status)"
  local d found=0
  for d in "$STATE_ROOT"/*/; do
    [ -d "$d" ] || continue
    instance "$(basename "$d")"; found=1
    local epid lpid
    epid="$(live_pid "$STATE/emulator.pid" qemu-system)"; lpid="$(live_pid "$STATE/loopback.pid" pw-loopback)"
    printf 'instance %s: emulator=%s serial=%s booted=%s pw-loopback=%s nodes=%s/%s/%s\n' "$N" \
      "${epid:-down}" "$SERIAL" "$( [ -n "$epid" ] && booted && echo yes || echo no)" "${lpid:-down}" \
      "$(node_exists "$FEED" && echo "$FEED" || echo -)" "$(node_exists "$MIC" && echo "$MIC" || echo -)" \
      "$(node_exists "$SPK" && echo "$SPK" || echo -)"
  done
  [ "$found" = 1 ] || echo "no instance started from this machine yet"
  [ ! -s "$ENDED" ] || echo "last session of this checkout: $(cat "$ENDED")"
  if [ -d "$DICTUS_LOCK" ] && [ -z "$(running_emulators)$(running_loopbacks)" ]; then
    echo "note: the lock is held but no emulator or pw-loopback runs; if its owner session is gone, it is stale:"
    echo "      check, then remove $DICTUS_LOCK by hand (lock.sh releases only its own token)"
  fi
}

case "$cmd" in
  build) build ;;
  start) start "${2:-1}" ;;
  session)
    # heavy.sh killed alone: be told, and stop the emulator, which has lost its lock.
    [ "${4:-}" = tied ] || exec setpriv --pdeathsig TERM "$0" session "$2" "$3" tied
    session "$2" "$3" ;;
  install) install_apk "${2:-1}" ;;
  play) play "${2:-}" "${3:-1}" ;;
  stop)
    shift; n=""; force=""
    for a in "$@"; do
      case "$a" in
        --force) force=--force ;;
        *) [ -z "$n" ] || { echo "usage: emulator-mic.sh stop [N] [--force] (one N only, got '$n' and '$a')" >&2; exit 2; }; n="$a" ;;
      esac
    done
    stop "${n:-1}" "$force" ;;
  status) status ;;
  *) echo "usage: emulator-mic.sh build | start [N] | install [N] | play <wav> [N] | stop [N] [--force] | status"; exit 2 ;;
esac
