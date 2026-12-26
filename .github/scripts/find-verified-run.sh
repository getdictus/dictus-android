#!/usr/bin/env bash
# Finds the pull request CI run that already tested the exact git tree of a push to develop.
# Read-only. Prints the reason of its decision and, when a run can be reused, writes
# run_url=<url> to $GITHUB_OUTPUT. Any doubt or API error means a full run: no run_url, exit 0.
#
# Usage: GH_TOKEN=... REPO=owner/name EVENT=push REF=refs/heads/develop BEFORE=<sha> SHA=<sha> \
#          .github/scripts/find-verified-run.sh
#
# WHY equal trees are not enough: a pull_request run tests the merge of the PR head into its
# base, not the head. The API does not give that merge commit, so it is proven by ancestry.
# BEFORE is develop's tip just before the push. When it is an ancestor of the head, so is every
# older tip of develop, and merging any of them into the head changes nothing: whenever the run
# started, it tested the head's tree. This holds while the PR's base was always develop, and
# while develop is never force-pushed.
set -euo pipefail

WORKFLOW=.github/workflows/ci.yml

# What the reused run must have played, as "job<TAB>step". A step that is missing, skipped or
# renamed means a full run, so a run that was itself shortened is never a proof.
REQUIRED_STEPS="\
Lint	Run lint
Unit Tests (app-libre)	Run unit tests
Unit Tests (app-playstore)	Run unit tests
Unit Tests (ime-debug)	Run unit tests
Unit Tests (ime-release)	Run unit tests
Unit Tests (others)	Run unit tests
Debug Build	Assemble debug APK (includes license report via Gradle dependency)
Debug Build	Check default Whisper library is ARMv8.0 only
Unit Tests + Debug Build	Check that every job succeeded"

# Files that change the build itself or the content of the Gradle cache. Only a run on develop
# writes that cache, so these always get one.
BUILD_FILES='(^|/)(gradle|third_party|buildSrc|build-logic)/|\.gradle(\.kts)?$|(^|/)gradle\.properties$|(^|/)gradlew(\.bat)?$|^\.gitmodules$|^third_party/|^\.github/(workflows|scripts)/'

full() {
  echo "Full run: $1"
  exit 0
}

api() {
  gh api "repos/$REPO/$1"
}

: "${REPO:?}" "${EVENT:?}" "${REF:?}" "${BEFORE:?}" "${SHA:?}"

[[ $EVENT == push && $REF == refs/heads/develop ]] || full "only a push to develop can reuse a run"
[[ $SHA =~ ^[0-9a-f]{40}$ && $BEFORE =~ ^[0-9a-f]{40}$ ]] || full "unexpected commit id"

commit=$(api "commits/$SHA") || full "cannot read the pushed commit"
parent=$(jq -r '.parents[0].sha' <<< "$commit") || full "cannot read the pushed commit's parent"
tree=$(jq -er '.commit.tree.sha' <<< "$commit") || full "cannot read the pushed commit's tree"
[[ $parent == "$BEFORE" ]] || full "the push holds more than one merge"

# The commit message only suggests a PR number, the PR itself has to confirm it.
subject=$(jq -r '.commit.message | split("\n")[0]' <<< "$commit") || full "cannot read the commit message"
[[ $subject =~ ^Merge\ pull\ request\ \#([0-9]+)\  || $subject =~ \(\#([0-9]+)\)$ ]] || full "no merged PR in the commit message"
pr=${BASH_REMATCH[1]}
pull=$(api "pulls/$pr") || full "cannot read PR #$pr"
jq -e --arg sha "$SHA" '.merged and .merge_commit_sha == $sha and .base.ref == "develop"' <<< "$pull" > /dev/null ||
  full "PR #$pr was not merged into develop by this commit"
head=$(jq -er '.head.sha' <<< "$pull") || full "cannot read the head of PR #$pr"
branch=$(jq -er '.head.ref' <<< "$pull") || full "cannot read the branch of PR #$pr"
owner=$(jq -er '.head.repo.owner.login' <<< "$pull") || full "the head repository of PR #$pr is gone"
repo=$(jq -er '.head.repo.full_name' <<< "$pull") || full "the head repository of PR #$pr is gone"

head_commit=$(api "commits/$head") || full "cannot read the head of PR #$pr"
[[ $(jq -r '.commit.tree.sha' <<< "$head_commit") == "$tree" ]] || full "develop's tree is not the tree of PR #$pr's head"

diff=$(api "compare/$BEFORE...$head") || full "cannot compare develop with the head of PR #$pr"
jq -e --arg before "$BEFORE" '.merge_base_commit.sha == $before' <<< "$diff" > /dev/null ||
  full "PR #$pr did not hold the last develop, its run tested another tree"
# GitHub lists 300 files at most.
jq -e '.files | length > 0 and length < 300' <<< "$diff" > /dev/null || full "the list of changed files may be cut"
files=$(jq -r '.files[] | .filename, (.previous_filename // empty)' <<< "$diff") || full "cannot read the changed files"
if build_file=$(grep -m1 -E "$BUILD_FILES" <<< "$files"); then
  full "$build_file changes the build or its cache"
fi

# A run started while the PR had another base tested another merge. A run does not say which PR it
# belongs to, so the branch must never have had a second PR.
events=$(gh api --paginate "repos/$REPO/issues/$pr/events?per_page=100" --jq '.[].event') || full "cannot read the events of PR #$pr"
! grep -qx base_ref_changed <<< "$events" || full "the base of PR #$pr was changed"
query=$(jq -rn --arg head "$owner:$branch" '"state=all&per_page=100&head=" + ($head | @uri)')
siblings=$(api "pulls?$query") || full "cannot list the PRs of the same branch"
jq -e 'type == "array" and length == 1 and .[0].base.ref == "develop"' <<< "$siblings" > /dev/null ||
  full "the branch of PR #$pr has had another PR"

runs=$(api "actions/workflows/${WORKFLOW##*/}/runs?event=pull_request&head_sha=$head&per_page=100") || full "cannot list the runs of PR #$pr"
ids=$(jq -r --arg head "$head" --arg branch "$branch" --arg repo "$repo" --arg path "$WORKFLOW" '
  .workflow_runs[]
  | select(.path == $path and .event == "pull_request" and .head_sha == $head and .head_branch == $branch and .head_repository.full_name == $repo)
  | select(.status == "completed" and .conclusion == "success" and .run_attempt == 1)
  | .id' <<< "$runs") || full "cannot read the runs of PR #$pr"

for id in $ids; do
  jobs=$(api "actions/runs/$id/jobs?filter=all&per_page=100") || full "cannot read the jobs of run $id"
  if jq -e --arg head "$head" --arg required "$REQUIRED_STEPS" '
    .jobs as $jobs
    | [$required | split("\n")[] | split("\t") | {job: .[0], step: .[1]}]
    | all(.[]; . as $want
        | [$jobs[] | select(.name == $want.job)]
        | length == 1
          and .[0].conclusion == "success" and .[0].head_sha == $head and .[0].run_attempt == 1
          and ([.[0].steps[] | select(.name == $want.step) | .conclusion] == ["success"]))
  ' <<< "$jobs" > /dev/null; then
    url="https://github.com/$REPO/actions/runs/$id"
    echo "Reuse: PR #$pr's run tested this tree ($tree): $url"
    if [[ -n ${GITHUB_OUTPUT:-} ]]; then
      echo "run_url=$url" >> "$GITHUB_OUTPUT"
    fi
    exit 0
  fi
done
full "no complete green first-attempt run on the head of PR #$pr"
