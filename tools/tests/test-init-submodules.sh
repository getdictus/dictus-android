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
run() {
  "$work/$1/tools/init-submodules.sh" > "$work/out" 2>&1 || fail "$1: exit $?"
  [[ -z "$(markers "$1")" ]] || fail "$1: marker left"
}
markers() { ls "$(git -C "$work/$1" rev-parse --absolute-git-dir)" | grep '^init-submodules' || true; }
alternates() { echo "$(git -C "$work/$1/third_party/lib" rev-parse --absolute-git-dir)/objects/info/alternates"; }
check() { # worktree, reused|fetched, optional alternates file content (none when absent)
  local tree="$work/$1" module
  module="$(git -C "$tree/third_party/lib" rev-parse --absolute-git-dir)"
  [[ "$(git -C "$tree/third_party/lib" rev-parse HEAD)" == "$wanted" ]] || fail "$1: wrong commit"
  [[ "$(git -C "$tree" submodule status)" == " $wanted third_party/lib"* ]] || fail "$1: status not clean"
  [[ -z "$(git -C "$tree" status --porcelain)" ]] || fail "$1: worktree not clean"
  [[ "$(cat "$module/objects/info/alternates" 2> /dev/null)" == "${3:-}" ]] || fail "$1: alternates: expected '${3:-none}'"
  git -C "$tree/third_party/lib" fsck --full > /dev/null 2>&1 || fail "$1: fsck"
  local got=fetched
  ! grep -q "reusing the objects" "$work/out" || got=reused
  [[ "$got" == "$2" ]] || fail "$1: $got, expected $2"
  echo "ok $1"
}

new_worktree fresh; run fresh; check fresh reused
run fresh; check fresh fetched                       # second run: nothing to do
run main; check main fetched                                   # the main clone never references itself

# The script is really killed (SIGKILL, its whole process group) when git starts the repack of
# --dissociate: git runs its own commands from GIT_EXEC_PATH, where `git` is a trap here.
new_worktree interrupted
mkdir "$work/exec"
ln -s "$(git --exec-path)"/* "$work/exec/"
rm "$work/exec/git"
cat > "$work/exec/git" <<TRAP
#!/usr/bin/env bash
[[ "\$1" != repack ]] || kill -KILL 0
exec "$(git --exec-path)/git" "\$@"
TRAP
chmod +x "$work/exec/git"
GIT_EXEC_PATH="$work/exec" setsid --wait "$work/interrupted/tools/init-submodules.sh" > "$work/out" 2>&1 \
  && fail "interrupted: not killed"
[[ -n "$(markers interrupted)" ]] || fail "interrupted: no marker"
module="$(git -C "$work/interrupted" rev-parse --absolute-git-dir)/modules/third_party/lib"
[[ "$(cat "$module/objects/info/alternates")" == "$modules/objects" ]] || fail "interrupted: no alternates"
run interrupted; check interrupted fetched

# An alternate configured on purpose is not ours: it stays, with or without a leftover marker.
git clone -q --bare "$work/lib" "$work/own.git"
for tree in on-purpose other-marker; do
  new_worktree "$tree"
  git -C "$work/$tree" submodule --quiet update --init --reference "$work/own.git"
  [[ "$(cat "$(alternates "$tree")")" == "$work/own.git/objects" ]] || fail "$tree: the case is not set up"
done
run on-purpose; check on-purpose fetched "$work/own.git/objects"
echo "$modules/objects" > "$(git -C "$work/other-marker" rev-parse --absolute-git-dir)/init-submodules.third_party-lib"
run other-marker; check other-marker fetched "$work/own.git/objects"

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
