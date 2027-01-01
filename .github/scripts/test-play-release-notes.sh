#!/usr/bin/env bash
set -euo pipefail

readonly script_dir="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
readonly notes="$script_dir/play-release-notes.sh"

repo="$(mktemp -d)"
trap 'rm -rf "${repo:?}"' EXIT
cd "$repo"
export GIT_CONFIG_GLOBAL=/dev/null GIT_CONFIG_NOSYSTEM=1
git init -q
git -c user.name=t -c user.email=t@t commit -q --allow-empty -m "Merge pull request"

tag() { git -c user.name=t -c user.email=t@t tag -a "$1" -m "$2"; }

assert_note() {
    local tag="$1" language="$2" expected="$3" actual
    actual="$("$notes" "$tag" 2>/dev/null | jq -r --arg language "$language" '.[] | select(.language == $language) | .text')"
    [[ "$actual" == "$expected" ]] || {
        printf 'Unexpected %s note for %s:\n%s\n' "$language" "$tag" "$actual" >&2
        exit 1
    }
}

generic_fr="Dictus 1.0.0 : améliorations et corrections. Détails : https://github.com/getdictus/dictus-android/releases/tag/v1.0.0"
generic_en="Dictus 1.0.0: improvements and fixes. Details: https://github.com/getdictus/dictus-android/releases/tag/v1.0.0"

# A lightweight tag has no notes.
git tag v1.0.0
assert_note v1.0.0 fr-FR "$generic_fr"
assert_note v1.0.0 en-US "$generic_en"

tag v2.0.0 $'Release\n\n[fr-FR]\n\nDes corrections.\nEt « un test ».\n\n[en-US]\nSome fixes.\n'
assert_note v2.0.0 fr-FR $'Des corrections.\nEt « un test ».'
assert_note v2.0.0 en-US 'Some fixes.'

# Accented characters count once, so exactly 500 of them fit; 501 fall back.
fits="$(printf 'é%.0s' {1..500})"
tag v3.0.0 "[fr-FR]
$fits
[en-US]
ok"
assert_note v3.0.0 fr-FR "$fits"

tag v1.0.1 "[fr-FR]
é$fits
[en-US]
ok"
assert_note v1.0.1 fr-FR "Dictus 1.0.1 : améliorations et corrections. Détails : https://github.com/getdictus/dictus-android/releases/tag/v1.0.1"
assert_note v1.0.1 en-US ok

# A version with a ReleaseNotes folder sends its highlights, whatever the tag says; so does its beta.
mkdir -p ReleaseNotes/4.0.0
printf 'Nouveautés de la 4.0.0\n\n## Highlights\n\nUn\nPremier point.\n\nDeux\nSecond point.\n\n## All changes\n\nTrois\nPas ici.\n' > ReleaseNotes/4.0.0/fr.txt
printf "What's new in 4.0.0\n\n## Highlights\n\nOne\nFirst point.\n\n## All changes\n\nThree\nNot here.\n" > ReleaseNotes/4.0.0/en.txt
tag v4.0.0 $'[fr-FR]\nLe tag.\n[en-US]\nThe tag.'
git tag v4.0.0-beta.1
for tag in v4.0.0 v4.0.0-beta.1; do
    assert_note "$tag" fr-FR $'Nouveautés de la 4.0.0\n• Un : Premier point.\n• Deux : Second point.'
    assert_note "$tag" en-US $'What\'s new in 4.0.0\n• One: First point.'
done

# The app trims every line, so CRLF and trailing spaces give the same note.
printf 'Nouveautés de la 4.0.0 \r\n\r\n## Highlights \r\n\r\nUn \r\nPremier point. \r\n \r\nDeux\r\nSecond point.\r\n\r\n## All changes\r\n\r\nTrois\r\nPas ici.\r\n' > ReleaseNotes/4.0.0/fr.txt
assert_note v4.0.0 fr-FR $'Nouveautés de la 4.0.0\n• Un : Premier point.\n• Deux : Second point.'

# A highlight's title may start with "## ": only a marker alone in its paragraph opens a section.
printf 'T\n\n## Highlights\n\nUn\nPremier.\n\n## Titres\nDeuxième.\n\n## All changes\nTroisième.\n\n## All changes\n\nA\nPas ici.\n' > ReleaseNotes/4.0.0/fr.txt
assert_note v4.0.0 fr-FR $'T\n• Un : Premier.\n• ## Titres : Deuxième.\n• ## All changes : Troisième.'

# Highlights over 500 characters fall back too.
printf 'T\n\n## Highlights\n\nUn\n%s\n\n## All changes\n\nA\nB.\n' "$fits" > ReleaseNotes/4.0.0/fr.txt
assert_note v4.0.0 fr-FR "Dictus 4.0.0 : améliorations et corrections. Détails : https://github.com/getdictus/dictus-android/releases/tag/v4.0.0"

printf 'play-release-notes tests passed\n'
