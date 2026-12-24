#!/usr/bin/env bash
# Prints the Play release notes of a tag as the JSON array gplay reads, in French and English.
#
#   play-release-notes.sh vX.Y.Z[-beta.N] > release-notes.json
#
# The notes are the highlights of ReleaseNotes/X.Y.Z/{fr,en}.txt, the file the app's What's new
# reads (#442): the title, then one "• title : sentence" line each. A beta reads its release's
# folder. Not every change, as iOS sends: Play takes 500 characters, the full list is over 2,000.
#
# A version without that folder uses the message of its annotated tag, one section per language:
#
#   [fr-FR]
#   Texte, 500 caractères au plus.
#   [en-US]
#   Text, 500 characters at most.
#
# Not "### Français" as in the GitHub release: `git tag -a` drops lines starting with #.
#
# A lightweight tag has no such message and Play refuses a note over 500 characters. Without
# notes that fit, the note becomes a one-liner pointing at the GitHub release, with a CI warning: short
# notes on a testing track are not worth failing a release.
set -euo pipefail

cd "$(git rev-parse --show-toplevel)"

readonly tag="$1"
readonly version="${tag#v}"
readonly limit=500
readonly release_url="https://github.com/getdictus/dictus-android/releases/tag/$tag"

# Prints what stands under a "[<language>]" line of the tag message, without surrounding blank lines.
section() {
    git tag --list --format='%(contents)' "$tag" \
        | awk -v heading="[$1]" '$0 == heading { on = 1; next } /^\[[a-z][a-z]-[A-Z][A-Z]\]$/ { on = 0 } on' \
        | sed -e '/./,$!d'
}

# Prints the title and the highlights of a notes file (the format of ReleaseNotes.kt, which trims
# every line: a CRLF file or a trailing space must not lose the highlights here either).
highlights() {
    sed -e 's/^[[:space:]]*//' -e 's/[[:space:]]*$//' "$1" | awk -v separator="$2" 'BEGIN { RS = ""; FS = "\n" }
        NR == 1 { print $1; next }
        NF == 1 && $1 == "## Highlights" { on = 1; next }
        NF == 1 && $1 == "## All changes" { on = 0 }
        on { print "• " $1 separator $2 }'
}

# Prints a language's note, or the fallback when there is none or it is too long for Play.
note() {
    local language="$1" separator="$2" fallback="$3" text
    local file="ReleaseNotes/${version%%-*}/${language%%-*}.txt"
    if [[ -f "$file" ]]; then
        text="$(highlights "$file" "$separator")"
    else
        text="$(section "$language")"
    fi
    if [[ -z "$text" ]] || (( $(jq -Rs 'length' <<< "$text") > limit + 1 )); then
        printf '::warning::Using the generic %s Play note for %s\n' "$language" "$tag" >&2
        text="$fallback"
    fi
    printf '%s' "$text"
}

fr="$(note fr-FR " : " "Dictus $version : améliorations et corrections. Détails : $release_url")"
en="$(note en-US ": " "Dictus $version: improvements and fixes. Details: $release_url")"

jq -n --arg fr "$fr" --arg en "$en" \
    '[{language: "fr-FR", text: $fr}, {language: "en-US", text: $en}]'
