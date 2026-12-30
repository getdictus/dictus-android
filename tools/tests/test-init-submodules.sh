#!/usr/bin/env bash
# tools/init-submodules.sh on throwaway repositories, no network: a worktree reuses the main
# clone's submodule objects and does not depend on them afterwards, and every other case ends
# with the same checkout through the normal fetch.
#
#   tools/tests/test-init-submodules.sh
set -euo pipefail

script="$(cd "$(dirname "$0")/.." && pwd)/init-submodules.sh"
# An inherited GIT_DIR (a hook, for instance) would point every git command here at that repository.
unset GIT_DIR GIT_WORK_TREE GIT_INDEX_FILE GIT_OBJECT_DIRECTORY GIT_ALTERNATE_OBJECT_DIRECTORIES GIT_COMMON_DIR
command -v setsid > /dev/null || { echo "setsid is required (util-linux)" >&2; exit 1; }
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

# The script is really killed (SIGKILL, its whole process group) when git reaches $STAGE: one of
# its own commands, which it runs from GIT_EXEC_PATH, where `git` is a trap here, or `template`,
# the first files of the new module, before HEAD (a huge template file keeps git there).
mkdir "$work/exec"
ln -s "$(git --exec-path)"/* "$work/exec/"
rm "$work/exec/git"
cat > "$work/exec/git" <<TRAP
#!/usr/bin/env bash
if [[ "\$STAGE \$1" == "template clone" ]]; then
  GIT_TEMPLATE_DIR="$work/template" "$(git --exec-path)/git" "\$@" &
  until compgen -G "\$MODULE/*" > /dev/null; do :; done
  kill -KILL 0
fi
[[ "\$1" != "\$STAGE" ]] || kill -KILL 0
exec "$(git --exec-path)/git" "\$@"
TRAP
chmod +x "$work/exec/git"
mkdir "$work/template"
truncate -s 3G "$work/template/huge"   # sparse: takes no room, and the kill comes long before its end
module_of() { echo "$(git -C "$work/$1" rev-parse --absolute-git-dir)/modules/third_party/lib"; }
kill_at() { # stage, worktree
  new_worktree "$2"
  STAGE="$1" MODULE="$(module_of "$2")" GIT_EXEC_PATH="$work/exec" \
    setsid --wait "$work/$2/tools/init-submodules.sh" > "$work/out" 2>&1 \
    && fail "$2: not killed"
  [[ -n "$(markers "$2")" ]] || fail "$2: no marker"
}
interrupt() { # worktree, the reference as git records it
  kill_at repack "$1"
  [[ "$(cat "$(module_of "$1")/objects/info/alternates")" == "$2/objects" ]] || fail "$1: no alternates"
}
interrupt interrupted "$modules"
run interrupted; check interrupted fetched

# Killed earlier, the module is not a repository yet (no HEAD) or has no commit yet (HEAD names a
# branch that does not exist): git cannot go on from there, so the script starts over.
kill_at template no-head
[[ ! -e "$(module_of no-head)/HEAD" && -f "$work/no-head/third_party/lib/.git" ]] || fail "no-head: the case is not set up"
kill_at rev-list no-commit
touch "$(module_of no-commit)/refs/heads/main.lock"   # what a kill a little later leaves: not a branch
[[ -e "$(module_of no-commit)/HEAD" ]] || fail "no-commit: the case is not set up"
for tree in no-head no-commit; do
  ! git --git-dir="$(module_of "$tree")" rev-parse -q --verify HEAD > /dev/null 2>&1 || fail "$tree: the case is not set up"
  cp -r "$(module_of "$tree")" "$work/$tree.before"
  marker="$(git -C "$work/$tree" rev-parse --absolute-git-dir)/$(markers "$tree")"
  # Without the marker the same module is not ours: git fails as it always did, nothing is removed.
  mv "$marker" "$work/marker"
  ! "$work/$tree/tools/init-submodules.sh" > "$work/out" 2>&1 || fail "$tree: git was expected to fail"
  diff -r "$work/$tree.before" "$(module_of "$tree")" > "$work/out" || fail "$tree: unmarked module touched"
  [[ -f "$work/$tree/third_party/lib/.git" ]] || fail "$tree: unmarked worktree touched"
  mv "$work/marker" "$marker"
  run "$tree"; check "$tree" reused
done

# A leftover marker beside a complete module: its own branches and commits stay.
new_worktree complete; run complete
git -C "$work/complete/third_party/lib" commit -q --allow-empty -m mine
git -C "$work/complete/third_party/lib" branch mine
echo "$modules/objects" > "$(git -C "$work/complete" rev-parse --absolute-git-dir)/init-submodules.third_party-lib"
run complete; check complete fetched
[[ "$(git -C "$work/complete/third_party/lib" log -1 --format=%s mine)" == mine ]] || fail "complete: a local commit was lost"

# Killed before git creates the module, then someone uses the submodule with plain git and leaves
# HEAD on no commit: the marker is there, but the script must not delete their work.
for tree in branch packed-branch stash detached no-head-file; do
  kill_at clone "$tree"
  git -C "$work/$tree" submodule --quiet update --init
  lib="$work/$tree/third_party/lib" module="$(module_of "$tree")"
  commit_on() { echo "$1" > "$lib/file"; git -C "$lib" commit -qam mine; }
  case "$tree" in
    stash) echo work > "$lib/file"; git -C "$lib" stash push -q -m mine ;;
    detached) commit_on detached ;;
    *) git -C "$lib" switch -q -c mine; commit_on branch ;;
  esac
  git -C "$lib" switch -q --orphan empty
  case "$tree" in
    packed-branch) git -C "$lib" pack-refs --all; rm "$module/index"
      [[ -z "$(find "$module/refs/heads" -type f)" ]] || fail "$tree: the case is not set up" ;;
    stash) git -C "$lib" branch -q -D main; rm "$module/index" ;;      # the stash alone
    detached) git -C "$lib" branch -q -D main ;;                       # the index alone
    no-head-file) rm "$module/HEAD" "$module/index" ;;
  esac
  echo untracked > "$lib/notes"
  cp -r "$module" "$work/$tree.before"; cp "$lib/.git" "$work/$tree.gitfile"
  ! "$work/$tree/tools/init-submodules.sh" > "$work/out" 2>&1 || fail "$tree: expected to stop"
  diff -r "$work/$tree.before" "$module" >> "$work/out" || fail "$tree: local work touched"
  cmp "$work/$tree.gitfile" "$lib/.git" >> "$work/out" && [[ -f "$lib/notes" ]] || fail "$tree: submodule files touched"
  grep -qF "nothing deleted in $module" "$work/out" || fail "$tree: no clear message"
  # Follow the message to the letter: the next run works and nothing is lost.
  sed -n 's/^  //p' "$work/out" > "$work/advice"
  (cd / && bash -e "$work/advice") > "$work/out" 2>&1 || fail "$tree: the advice does not work"
  run "$tree"; check "$tree" fetched
  git -C "$lib" log --all --reflog --format=%s -- file | grep -x '\(On (no branch): \)\?mine' > /dev/null \
    || fail "$tree: a local commit was lost"
  git -C "$lib" log --all --format= --name-only | grep -x notes > /dev/null || fail "$tree: an untracked file was lost"
done

# The same when the main clone's module directory is a symlink: git records where it leads.
git -C "$modules" config core.worktree "$work/main/third_party/lib"   # relative until here
mv "$modules" "$work/elsewhere"
ln -s "$work/elsewhere" "$modules"
interrupt symlink "$work/elsewhere"
run symlink; check symlink fetched
rm "$modules"
mv "$work/elsewhere" "$modules"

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
for tree in fresh interrupted no-head no-commit symlink; do
  git -C "$work/$tree/third_party/lib" fsck --full > /dev/null 2>&1 || fail "$tree: depends on the reference"
  git -C "$work/$tree/third_party/lib" log --oneline > /dev/null || fail "$tree: history lost"
done
new_worktree no-reference; run no-reference; check no-reference fetched
echo "all passed"
