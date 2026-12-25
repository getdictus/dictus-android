#!/usr/bin/env bash
# Puts the Android jars that Robolectric needs in ~/.m2, where it looks before downloading.
#
# WHY: Robolectric downloads them from Maven Central while the tests run, without a retry, and
# Central refuses GitHub's runners at times (HTTP 429): every Robolectric test of the job then
# fails. Google's mirror of Central comes first, Central second, in turn. A jar that cannot be
# fetched leaves a warning on the run and Robolectric downloads it itself, as before: if that
# fails too, the tests fail.
#
# Run it before the tests, never beside them: when its own download fails, Robolectric deletes
# the jar from ~/.m2, even one that this script has just put there. It takes LIMIT seconds at
# most and leaves no process behind.
#
# The list follows the Robolectric version and the `sdk =` of the tests (CONTRIBUTING.md,
# Testing): a jar missing here only loses its retries. A jar that does not match its checksum is
# not installed.
set -uo pipefail

JARS="\
11-robolectric-6757853-i7 7f4accae465a47e75e7591877b98e71fb982a908cffc4ba4b3ca0319cb6a0a10
13-robolectric-9030017-i7 1c3fd182c03d47626686ca3b39c4ec5bdb0898b1056f4eb8f96f32c6209a5c04
15-robolectric-12650502-i7 33c2d7cc4186d4605269d5d411fa1818972c5b30a9f70bfbbd3d430b076af52f"
SOURCES=(https://maven-central.storage-download.googleapis.com/maven2 https://repo1.maven.org/maven2)
ARTIFACT=org/robolectric/android-all-instrumented
REPOSITORY=${ROBOLECTRIC_REPOSITORY:-$HOME/.m2/repository}
LIMIT=60    # seconds, for everything
ATTEMPT=20  # seconds, for one download, so that a stalled source leaves time for the other

# Tries to put one jar in place. Leaves the last reason of a failure in $cause.
fetch() {
  local version=$1 sha256=$2 name=$3 pause source left
  local dir=$REPOSITORY/$ARTIFACT/$version
  [[ ! -f $dir/$name ]] || return 0
  cause=$(mkdir -p "$dir" 2>&1) || return 1
  tmp=$(mktemp "$dir/.fetch.XXXXXX" 2>&1) || { cause=$tmp tmp=; return 1; }
  for pause in 1 2 4 8 0; do
    for source in "${SOURCES[@]}"; do
      left=$((LIMIT - SECONDS))
      ((left > 0)) || return 1
      # No `curl --retry`: it obeys Retry-After, which can be longer than the limit.
      if ! cause=$(curl -fsSL --connect-timeout 10 --max-time $((left < ATTEMPT ? left : ATTEMPT)) \
        "$source/$ARTIFACT/$version/$name" -o "$tmp" 2>&1); then
        cause="$source: ${cause//$'\n'/ }"
      elif ! sha256sum --check --status <<< "$sha256  $tmp"; then
        cause="$source: wrong SHA-256 checksum"
      elif ! cause=$(mv -T "$tmp" "$dir/$name" 2>&1); then # whole or not at all
        return 1
      else
        echo "$(date -u +%T) Robolectric jar ready: $name from $source"
        return 0
      fi
      echo "$(date -u +%T) Robolectric jar refused: $name from $cause"
    done
    ((SECONDS + pause < LIMIT)) || return 1
    sleep "$pause"
  done
  return 1
}

fetch_or_warn() {
  local name=android-all-instrumented-$1.jar cause= tmp=
  fetch "$1" "$2" "$name" && return
  [[ -z $tmp ]] || rm -f "$tmp"
  echo "::warning title=Robolectric jar not fetched::$name after $SECONDS s. Last cause: $cause. Robolectric will try by itself."
}

while read -r version sha256; do fetch_or_warn "$version" "$sha256" & done <<< "$JARS"
wait
