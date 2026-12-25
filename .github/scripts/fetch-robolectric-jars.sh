#!/usr/bin/env bash
# Puts the Android jars that Robolectric needs in ~/.m2, where it looks before downloading.
#
# Usage: fetch-robolectric-jars.sh > <log>
#        fetch-robolectric-jars.sh --report <log>   shows the log, never waits for the downloads
#
# WHY: Robolectric downloads them from Maven Central while the tests run, without a retry, and
# Central refuses GitHub's runners at times (HTTP 429): every Robolectric test of the job then
# fails. Google's mirror of Central comes first, Central second, in turn. Meant to run in the
# background while Gradle compiles. If it fails, it leaves a warning on the run and Robolectric
# downloads them itself, as before: if that fails too, the tests fail.
#
# The list follows the Robolectric version and the `sdk =` of the tests (CONTRIBUTING.md,
# Testing): a jar missing here only loses its retries. A jar that does not match its checksum is
# not installed.
#
# --report adds a warning for each jar still being fetched when Gradle ends.
set -uo pipefail

JARS="\
11-robolectric-6757853-i7 7f4accae465a47e75e7591877b98e71fb982a908cffc4ba4b3ca0319cb6a0a10
13-robolectric-9030017-i7 1c3fd182c03d47626686ca3b39c4ec5bdb0898b1056f4eb8f96f32c6209a5c04
15-robolectric-12650502-i7 33c2d7cc4186d4605269d5d411fa1818972c5b30a9f70bfbbd3d430b076af52f"
SOURCES=(https://maven-central.storage-download.googleapis.com/maven2 https://repo1.maven.org/maven2)
ARTIFACT=org/robolectric/android-all-instrumented
REPOSITORY=${ROBOLECTRIC_REPOSITORY:-$HOME/.m2/repository}

fetch() {
  local version=$1 sha256=$2 name=android-all-instrumented-$1.jar tmp source cause causes
  local dir=$REPOSITORY/$ARTIFACT/$version
  if [[ -f $dir/$name ]]; then
    echo "Robolectric jar ready: $name was already there"
    return 0
  fi
  mkdir -p "$dir"
  tmp=$(mktemp "$dir/.fetch.XXXXXX")
  for pause in 1 2 4 8 0; do
    causes=
    for source in "${SOURCES[@]}"; do
      # No `curl --retry`: it obeys Retry-After, which can be longer than the compilation.
      if ! cause=$(curl -fsSL --connect-timeout 10 --max-time 120 "$source/$ARTIFACT/$version/$name" -o "$tmp" 2>&1); then
        cause=${cause//$'\n'/ }
      elif ! sha256sum --check --status <<< "$sha256  $tmp"; then
        cause="wrong SHA-256 checksum"
      else
        # Moved whole, so Robolectric never sees half a jar.
        mv "$tmp" "$dir/$name"
        echo "$(date -u +%T) Robolectric jar ready: $name from $source"
        return 0
      fi
      echo "$(date -u +%T) Robolectric jar refused: $name from $source: $cause"
      causes+=" $source: $cause."
    done
    sleep "$pause"
  done
  rm -f "$tmp"
  echo "::warning title=Robolectric jar not fetched::$name.$causes Robolectric will try by itself."
}

if [[ ${1:-} == --report ]]; then
  cat "$2"
  while read -r version _; do
    name=android-all-instrumented-$version.jar
    if ! grep -qE "(jar ready: |not fetched::)$name" "$2"; then
      last=$(grep "refused: $name" "$2" | tail -n 1)
      echo "::warning title=Robolectric jar still being fetched::$name was not ready when Gradle ended. ${last:-No answer from the first source yet.}"
    fi
  done <<< "$JARS"
  exit 0 # the step keeps Gradle's exit code
fi

while read -r version sha256; do fetch "$version" "$sha256" & done <<< "$JARS"
wait
