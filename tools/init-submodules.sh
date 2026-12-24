#!/usr/bin/env bash
# Check out the submodules (third_party/whisper.cpp) of this worktree: the same result as
# `git submodule update --init`, faster in a fresh worktree.
#
#   tools/init-submodules.sh
#
# git keeps one submodule repository per worktree, so each new worktree downloads whisper.cpp's
# whole history again. When the main clone already has the commit, its objects are copied from
# there (--reference) and only what it lacks is downloaded. --dissociate makes the copy complete:
# the worktree keeps working when the main clone's submodule is gone. In any other case (no such
# commit, main clone itself, submodule already here) this is the normal command.
set -euo pipefail

cd "$(dirname "$0")/.."
common="$(git rev-parse --path-format=absolute --git-common-dir)"
own="$(git rev-parse --absolute-git-dir)"

while read -r -u 3 key path; do
  name="${key#submodule.}"
  name="${name%.path}"
  commit="$(git rev-parse ":$path")"
  reference="$common/modules/$name"
  module="$own/modules/$name"

  if [[ ! -e "$module" ]] && git --git-dir="$reference" cat-file -e "$commit^{commit}" 2> /dev/null; then
    echo "$path: reusing the objects of $reference"
    git submodule update --init --reference "$reference" --dissociate -- "$path" \
      || { echo "$path: could not reuse them, normal fetch" >&2; git submodule update --init -- "$path"; }
  else
    git submodule update --init -- "$path"
  fi

  # Left behind only if an earlier run was killed before --dissociate: finish its work.
  if [[ -e "$module/objects/info/alternates" ]]; then
    git --git-dir="$module" repack -a -d -q
    rm -f "$module/objects/info/alternates"
  fi
done 3< <(git config -f .gitmodules --get-regexp '^submodule\..*\.path$')

git submodule status
