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
  # Names the reference while this script uses one, so a killed run can be told from an
  # alternate someone configured on purpose.
  marker="$own/init-submodules.${name//\//-}"

  # A run of this script was killed while git was still creating the module: HEAD leads to no
  # commit and git cannot go on from there. Start over. A module without the marker is not ours.
  if [[ -e "$marker" && -e "$module" ]] && ! git --git-dir="$module" rev-parse -q --verify HEAD > /dev/null 2>&1; then
    # The marker may be older than the module: if someone used it since, it has a branch, a stash or
    # an index, which a killed run never leaves without a commit (only a .lock, not a branch). Read
    # from the files, as git refuses a repository without HEAD; a failed read stops the script.
    work="$(cd "$module" \
      && find . \( -path './refs/heads/*' -o -path ./refs/stash -o -path ./index \) ! -type d ! -name '*.lock' \
      && { [[ ! -e packed-refs ]] || sed -n '/ refs\/heads\//p; / refs\/stash$/p' packed-refs; })"
    if [[ -n "$work" ]]; then
      git="$(printf 'git --git-dir=%q --work-tree=%q' "$module" "$PWD/$path")"
      head=""   # git refuses the repository when HEAD is lost: the message then starts with a new one
      git --git-dir="$module" rev-parse --git-dir > /dev/null 2>&1 \
        || head="$(printf '\n  echo "ref: refs/heads/recovered" > %q' "$module/HEAD")"
      cat >&2 <<EOF
$path: STOPPED, nothing deleted in $module
It holds local work (a branch, a stash or an index), but its HEAD leads to no commit.
Commit what is in the submodule now, then run this script again:$head
  $git add -A
  $git commit --allow-empty -m "Keep local work"
EOF
      exit 1
    fi
    rm -f "$path/.git"
    rm -rf "${module:?}"
  fi

  if [[ ! -e "$module" ]] && git --git-dir="$reference" cat-file -e "$commit^{commit}" 2> /dev/null; then
    echo "$path: reusing the objects of $reference"
    echo "$(cd "$reference" && pwd -P)/objects" > "$marker"   # as git writes it in alternates
    git submodule update --init --reference "$reference" --dissociate -- "$path" \
      || { echo "$path: could not reuse them, normal fetch" >&2; git submodule update --init -- "$path"; }
  else
    git submodule update --init -- "$path"
  fi

  # A run of this script was killed before --dissociate ended: finish its work. Any other
  # alternates file is not ours and stays.
  alternates="$module/objects/info/alternates"
  if [[ -e "$marker" && -e "$alternates" && "$(< "$alternates")" == "$(< "$marker")" ]]; then
    git --git-dir="$module" repack -a -d -q
    rm -f "$alternates"
  fi
  rm -f "$marker"
done 3< <(git config -f .gitmodules --get-regexp '^submodule\..*\.path$')

git submodule status
