#!/usr/bin/env bash
# Puts the Android jars that Robolectric needs in ~/.m2, where it looks before downloading.
#
# WHY: Robolectric downloads them from Maven Central while the tests run, without a retry, so
# one refused request fails every Robolectric test of the job. Meant to run in the background
# while Gradle compiles. If it fails or is late, Robolectric downloads them itself, as before.
#
# The list follows the Robolectric version and the `sdk =` of the tests: a jar missing here
# only loses its retries. A jar that does not match its checksum is not installed.
set -uo pipefail

JARS="\
11-robolectric-6757853-i7 7f4accae465a47e75e7591877b98e71fb982a908cffc4ba4b3ca0319cb6a0a10
13-robolectric-9030017-i7 1c3fd182c03d47626686ca3b39c4ec5bdb0898b1056f4eb8f96f32c6209a5c04
15-robolectric-12650502-i7 33c2d7cc4186d4605269d5d411fa1818972c5b30a9f70bfbbd3d430b076af52f"
ARTIFACT=org/robolectric/android-all-instrumented
REPOSITORY=${ROBOLECTRIC_REPOSITORY:-$HOME/.m2/repository}

fetch() {
  local version=$1 sha256=$2 name=android-all-instrumented-$1.jar tmp
  local dir=$REPOSITORY/$ARTIFACT/$version
  [[ ! -f $dir/$name ]] || return 0
  mkdir -p "$dir"
  tmp=$(mktemp "$dir/.fetch.XXXXXX")
  if curl -fsSL --retry 6 --retry-all-errors --connect-timeout 10 \
      "https://repo1.maven.org/maven2/$ARTIFACT/$version/$name" -o "$tmp" &&
    sha256sum --check --status <<< "$sha256  $tmp"; then
    # Moved whole, so Robolectric never sees half a jar.
    mv "$tmp" "$dir/$name"
    echo "Robolectric jar ready: $name"
  else
    rm -f "$tmp"
    echo "Robolectric jar not fetched: $name"
  fi
}

while read -r version sha256; do fetch "$version" "$sha256" & done <<< "$JARS"
wait
