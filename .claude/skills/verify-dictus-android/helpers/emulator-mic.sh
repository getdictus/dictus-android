#!/usr/bin/env bash
# Android emulator with a virtual microphone fed from a WAV file, under the emulator lock.
#   emulator-mic.sh build            ./gradlew assemble<Flavor>Debug $DICTUS_EMULATOR_GRADLE_PROP (x86_64
#                                    libs), then ./gradlew --stop; refused while an emulator runs
#   emulator-mic.sh start [N]        take the emulator lock, create the PipeWire virtual mic N
#                                    (sink dictus_feed_N -> source dictus_mic_N), boot the AVD
#                                    on it, wait for boot_completed, print the serial
#   emulator-mic.sh install [N]      adb install -r the debug APK, make Dictus the IME, grant the mic
#   emulator-mic.sh play <wav> [N]   play a WAV into dictus_feed_N (blocking); the AVD hears it
#   emulator-mic.sh stop [N] [--force]
#                                    kill the emulator and the virtual mic, release the lock
#                                    (safe twice, safe when nothing runs); refused while another
#                                    session holds the emulator lock, unless --force
#   emulator-mic.sh status           lock owner, then per instance: pids, serial, PipeWire nodes
# N defaults to 1; the serial is emulator-<5552+2N> (N=1 -> emulator-5554). One emulator at a
# time on this machine (12 GB): start waits while another session holds the emulator lock, or
# while any qemu-system or Gradle daemon runs (looks every 2 s, up to 30 min). A lock older than
# 45 min with no qemu-system and no pw-loopback running is stale: lock.sh acquire removes it under
# the lock's flock and says so.
# Overrides: DICTUS_AVD (dictus_api35), DICTUS_EMU_MEMORY (2048), DICTUS_EMU_WAIT_MIN (30, 0 =
# refuse at once), DICTUS_EMU_STALE_MIN (45), DICTUS_EMU_BOOT_TIMEOUT (300 s).
set -euo pipefail
H="$(cd "$(dirname "$0")" && pwd)"
export DICTUS_LOCK_NAME=emulator
source "$H/env.sh"
EMULATOR_BIN="$ANDROID_HOME/emulator/emulator"
AVD="${DICTUS_AVD:-dictus_api35}"
STATE_ROOT="$DICTUS_PROOFS/emulator-mic"
# Match process names, not whole command lines: a shell whose command line merely mentions
# "qemu-system" (an agent's own pgrep) must not count as a running emulator.
running_emulators() { pgrep -a '^qemu-system' || true; }
running_gradle() { pgrep -af '^[^ ]*java .*GradleDaemon' || true; }
running_loopbacks() { pgrep -ax pw-loopback || true; }
WAIT_MIN="${DICTUS_EMU_WAIT_MIN:-30}"; POLL_SEC=2; STALE_MIN="${DICTUS_EMU_STALE_MIN:-45}"

cmd="${1:-status}"
die() { echo "error: $*" >&2; exit 1; }
instance() {
  local n="${1:-1}"
  [[ "$n" =~ ^[1-9]$ ]] || die "instance N must be 1..9, got '$n'"
  N="$n"; PORT=$((5552 + 2 * N)); SERIAL="emulator-$PORT"
  FEED="dictus_feed_$N"; MIC="dictus_mic_$N"; SPK="dictus_spk_$N"; STATE="$STATE_ROOT/$N"
}
# pid from a state file, only if it is alive and still runs the expected command.
live_pid() {
  local file="$1" pattern="$2" pid
  pid="$(cat "$file" 2>/dev/null || true)"
  [ -n "$pid" ] && kill -0 "$pid" 2>/dev/null && tr '\0' ' ' < "/proc/$pid/cmdline" 2>/dev/null | grep -- "$pattern" >/dev/null && echo "$pid"
  return 0
}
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
# Look every second until the emulator has booted: 0 booted, 1 at the time limit, 2 emulator gone.
# Looks before it gives up, so a boot that ends during the last pause counts.
wait_booted() {
  local limit="${DICTUS_EMU_BOOT_TIMEOUT:-300}" begun=$SECONDS left
  while :; do
    left=$((limit - (SECONDS - begun)))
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

# Wait (up to WAIT_MIN) until no emulator and no Gradle daemon runs on this machine. Looks every
# POLL_SEC, prints only when what it waits for changes.
wait_machine_idle() {
  local deadline=$(( $(date +%s) + WAIT_MIN * 60 )) busy said=""
  while busy="$(running_emulators; running_gradle)"; [ -n "$busy" ]; do
    [ "$(date +%s)" -ge "$deadline" ] && die "machine still busy after $WAIT_MIN min: $(echo "$busy" | cut -c1-160)"
    if [ "$busy" != "$said" ]; then
      [ -d "$DICTUS_LOCK" ] && echo "emulator lock held by: $(lock_owner_line)"
      echo "busy (an emulator or a Gradle build runs), waiting:"; echo "$busy" | cut -c1-160
      said="$busy"
    fi
    sleep "$POLL_SEC"
  done
}

build() {
  if [ -n "$(running_emulators)" ]; then die "an emulator runs: stop it before building (12 GB RAM)"; fi
  # The flavor of env.sh (DICTUS_FLAVOR, libre by default), so the APK built is the one installed.
  echo "building: ./gradlew assemble${DICTUS_FLAVOR_TASK}Debug $DICTUS_EMULATOR_GRADLE_PROP"
  (cd "$REPO_ROOT" && ./gradlew "assemble${DICTUS_FLAVOR_TASK}Debug" "$DICTUS_EMULATOR_GRADLE_PROP" && ./gradlew --stop)
  echo "BUILT $DICTUS_APK"
}

install_apk() {
  instance "${1:-1}"
  booted || die "$SERIAL is not booted: start $N first"
  [ -f "$DICTUS_APK" ] || die "no APK at $DICTUS_APK: run 'emulator-mic.sh build' first"
  unzip -l "$DICTUS_APK" | grep 'lib/x86_64/' >/dev/null || die "$DICTUS_APK has no lib/x86_64: build it with 'emulator-mic.sh build'"
  adb -s "$SERIAL" install -r "$DICTUS_APK"
  adb -s "$SERIAL" shell pm grant "$DICTUS_PKG" android.permission.RECORD_AUDIO
  adb -s "$SERIAL" shell ime enable "$DICTUS_IME" >/dev/null
  adb -s "$SERIAL" shell ime set "$DICTUS_IME" >/dev/null
  echo "INSTALLED on $SERIAL: $(adb -s "$SERIAL" shell dumpsys package "$DICTUS_PKG" | grep -m1 versionName | tr -d ' \r'), IME $DICTUS_IME"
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

  # Wait for the machine before taking the lock, so a build elsewhere is not blocked by an idle
  # holder; check again once the lock is ours.
  wait_machine_idle
  DICTUS_LOCK_STALE_MIN="$STALE_MIN" DICTUS_LOCK_WAIT_MIN="$WAIT_MIN" \
    "$H/lock.sh" acquire "emulator-mic $N" \
    || die "emulator lock not acquired (see the owner above); nothing started"
  # From here a failure undoes this start (emulator, virtual mic, lock): nothing is left half up.
  trap '[ "$?" = 0 ] || { echo "start failed: undoing" >&2; stop "$N" >&2; }' EXIT
  mkdir -p "$STATE"
  wait_machine_idle

  if [ -z "$(live_pid "$STATE/loopback.pid" pw-loopback)" ]; then
    node_exists "$FEED" && die "PipeWire node $FEED exists but is not ours (no live pid in $STATE); remove it first"
    # Capture side = a sink apps can play into; playback side = a source the emulator records.
    setsid pw-loopback -n "dictus-virtual-mic-$N" \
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
    setsid pw-loopback -n "dictus-virtual-speaker-$N" \
      --capture-props="media.class=Audio/Sink node.name=$SPK node.description=Dictus-speaker-$N audio.position=[MONO]" \
      --playback-props="node.autoconnect=false node.name=${SPK}_drop audio.position=[MONO]" \
      > "$STATE/speaker.log" 2>&1 < /dev/null &
    echo $! > "$STATE/speaker.pid"
    for _ in $(seq 1 20); do node_exists "$SPK" && break; sleep 0.25; done
    node_exists "$SPK" || die "virtual speaker $SPK did not appear (see $STATE/speaker.log)"
  fi

  # Not -no-window: it selects qemu-system-*-headless, whose PulseAudio driver is a stub
  # (emulator 37.1.11: "Could not init `pa' audio driver", the guest records silence). The Qt
  # binary links libpulse; -qt-hide-window with Qt's offscreen platform keeps it windowless.
  PULSE_SOURCE="$MIC" PULSE_SINK="$SPK" QEMU_PA_SOURCE="$MIC" QEMU_PA_SINK="$SPK" QT_QPA_PLATFORM=offscreen setsid "$EMULATOR_BIN" -avd "$AVD" -port "$PORT" \
    -memory "${DICTUS_EMU_MEMORY:-2048}" -qt-hide-window -no-snapshot-save -no-boot-anim \
    -gpu swiftshader_indirect -allow-host-audio -grpc "$((PORT + 3000))" -grpc-use-token \
    > "$STATE/emulator.log" 2>&1 < /dev/null &
  echo $! > "$STATE/emulator.pid"
  # The launcher may hand over to a qemu-system process: record that one (it carries our -port).
  local qpid=""
  for _ in $(seq 1 40); do
    qpid="$(pgrep -f "^[^ ]*qemu-system[^ ]* .*-port $PORT( |\$)" | head -1 || true)"
    [ -n "$qpid" ] && break; sleep 0.5
  done
  [ -n "$qpid" ] || die "no qemu-system process for port $PORT (see $STATE/emulator.log)"
  echo "$qpid" > "$STATE/emulator.pid"
  echo "emulator: avd=$AVD serial=$SERIAL pid=$(cat "$STATE/emulator.pid") source=$MIC sink=$SPK (log $STATE/emulator.log)"

  local boot_start=$SECONDS result=0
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
  echo "booted in ~$((SECONDS - boot_start))s"
  echo "SERIAL $SERIAL"
}

play() {
  local wav="${1:-}"; instance "${2:-1}"
  [ -f "$wav" ] || die "no WAV file '$wav'"
  node_exists "$FEED" || die "no PipeWire node $FEED: run 'emulator-mic.sh start $N' first"
  sleep 0.3   # lead-in: let the recorder settle before the first word
  echo "playing $wav -> $FEED"
  pw-play --target "$FEED" "$wav"
  echo "PLAYED $(basename "$wav")"
}

stop() {
  instance "${1:-1}"
  local force="${2:-}" pid
  if [ -d "$DICTUS_LOCK" ] && ! lock_is_mine; then
    [ "$force" = --force ] || die "the emulator lock belongs to another session: [$(lock_owner_line)]. Its emulator is not yours to stop: wait for that session, or, if it is gone, run 'emulator-mic.sh stop $N --force' (the lock stays; lock.sh acquire removes it once stale)"
    echo "warn: --force: stopping instance $N although the emulator lock belongs to [$(lock_owner_line)]" >&2
  fi
  pid="$(live_pid "$STATE/emulator.pid" qemu-system)"
  if [ -n "$pid" ]; then
    # adb failed or stalled: ask the process itself, then give it the same 30 s.
    adb_within 10 emu kill >/dev/null 2>&1 || signal_live TERM "$STATE/emulator.pid" qemu-system
    for _ in $(seq 1 30); do [ -n "$(live_pid "$STATE/emulator.pid" qemu-system)" ] || break; sleep 1; done
    if [ -n "$(live_pid "$STATE/emulator.pid" qemu-system)" ]; then
      signal_live TERM "$STATE/emulator.pid" qemu-system; sleep 2
      signal_live KILL "$STATE/emulator.pid" qemu-system; sleep 1
    fi
    [ -n "$(live_pid "$STATE/emulator.pid" qemu-system)" ] || echo "emulator $SERIAL stopped (pid $pid)"
  else
    echo "emulator $N: not running"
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
  rm -f "$STATE/emulator.pid" "$STATE/loopback.pid" "$STATE/speaker.pid" "$STATE/serial"
  if other_instances_running; then
    echo "emulator lock kept: instance $OTHER still runs"
  else
    "$H/lock.sh" release || true
  fi
  echo "STOPPED $N"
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
  if [ -d "$DICTUS_LOCK" ] && [ -z "$(running_emulators)$(running_loopbacks)" ]; then
    echo "note: the lock is held but no emulator or pw-loopback runs; if its owner session is gone, it is stale:"
    echo "      check, then remove $DICTUS_LOCK by hand (lock.sh releases only its own token)"
  fi
}

case "$cmd" in
  build) build ;;
  start) start "${2:-1}" ;;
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
