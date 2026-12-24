#!/usr/bin/env bash
# tools/init-submodules.sh on throwaway repositories, no network: a worktree reuses the main
# clone's submodule objects and does not depend on them afterwards, and every other case ends
# with the same checkout through the normal fetch.
#
#   tools/tests/test-init-submodules.sh
set -euo pipefail

script="$(cd "$(dirname "$0")/.." && pwd)/init-submodules.sh"
work="$(mktemp -d)"
trap 'rm -rf "${work:?}"' EXIT
# The submodule's URL is a local path here, which git refuses for a submodule by default.
export GIT_CONFIG_GLOBAL="$work/gitconfig" GIT_CONFIG_NOSYSTEM=1
git config --global protocol.file.allow always
git config --global user.name test
git config --global user.email test@example.invalid
git config --global init.defaultBranch main

fail() { echo "FAIL $1" >&2; cat "$work/out" >&2; exit 1; }

git init -q "$work/lib"
for i in 1 2 3; do
  echo "$i" > "$work/lib/file"
  git -C "$work/lib" add file
  git -C "$work/lib" commit -qm "$i"
done
wanted="$(git -C "$work/lib" rev-parse HEAD~1)"   # not a branch tip, as a pinned commit is

git init -q "$work/main"
mkdir "$work/main/tools"
cp "$script" "$work/main/tools/"
git -C "$work/main" submodule --quiet add "file://$work/lib" third_party/lib
git -C "$work/main/third_party/lib" checkout -q "$wanted"
git -C "$work/main" add . && git -C "$work/main" commit -qm init
modules="$work/main/.git/modules/third_party/lib"

new_worktree() { git -C "$work/main" worktree add -q --detach "$work/$1"; }
run() { "$work/$1/tools/init-submodules.sh" > "$work/out" 2>&1 || fail "$1: exit $?"; }
check() { # worktree, reused|fetched
  local tree="$work/$1" module
  module="$(git -C "$tree/third_party/lib" rev-parse --absolute-git-dir)"
  [[ "$(git -C "$tree/third_party/lib" rev-parse HEAD)" == "$wanted" ]] || fail "$1: wrong commit"
  [[ "$(git -C "$tree" submodule status)" == " $wanted third_party/lib"* ]] || fail "$1: status not clean"
  [[ -z "$(git -C "$tree" status --porcelain)" ]] || fail "$1: worktree not clean"
  [[ ! -e "$module/objects/info/alternates" ]] || fail "$1: alternates left"
  git -C "$tree/third_party/lib" fsck --full > /dev/null 2>&1 || fail "$1: fsck"
  local got=fetched
  ! grep -q "reusing the objects" "$work/out" || got=reused
  [[ "$got" == "$2" ]] || fail "$1: $got, expected $2"
  echo "ok $1"
}

new_worktree fresh; run fresh; check fresh reused
run fresh; check fresh fetched                       # second run: nothing to do
"$work/main/tools/init-submodules.sh" > "$work/out" 2>&1 || fail main
check main fetched                                   # the main clone never references itself

# A run killed between the clone and --dissociate leaves an alternates file.
new_worktree interrupted
git -C "$work/interrupted" submodule --quiet update --init --reference "$modules"
[[ -e "$(git -C "$work/interrupted/third_party/lib" rev-parse --absolute-git-dir)/objects/info/alternates" ]] \
  || fail "interrupted: the case is not set up"
run interrupted; check interrupted fetched

# A reference git refuses (shallow) falls back to the normal fetch.
git -C "$modules" rev-parse HEAD > "$modules/shallow"
new_worktree shallow; run shallow
grep -q "normal fetch" "$work/out" || fail "shallow: no fallback"
check shallow reused
rm "$modules/shallow"

# The reference disappears: the worktrees made from it still work, a new one fetches.
mv "$modules" "$work/gone"
for tree in fresh interrupted; do
  git -C "$work/$tree/third_party/lib" fsck --full > /dev/null 2>&1 || fail "$tree: depends on the reference"
  git -C "$work/$tree/third_party/lib" log --oneline > /dev/null || fail "$tree: history lost"
done
new_worktree no-reference; run no-reference; check no-reference fetched
echo "all passed"
