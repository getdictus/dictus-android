#!/usr/bin/env bash
# Tests find-verified-run.sh against a fake `gh` that answers from files, one per API path, and
# its REQUIRED_STEPS against ci.yml (or the workflow file given as argument). Also plays the last
# step of that workflow, which tells a wanted skip from a wrong one.
set -euo pipefail

workflow=$(realpath "${1:-$(dirname "$0")/../workflows/ci.yml}")
cd "$(dirname "$0")"
script=$PWD/find-verified-run.sh
tmp=$(mktemp -d)
trap 'rm -rf "${tmp:?}"' EXIT
failures=0

sha() { printf "%040d" "$1"; }
BEFORE=$(sha 1) HEAD=$(sha 2) MERGE=$(sha 3) TREE=$(sha 4)

mkdir "$tmp/bin"
cat > "$tmp/bin/gh" <<'GH'
#!/usr/bin/env bash
# gh api [--paginate] <path> [--jq <filter>]
shift
[[ $1 != --paginate ]] || shift
file=$FIXTURES/$(tr '/?&=:%' '_' <<< "${1#repos/o/r/}")
[[ -f $file ]] || { echo "gh: HTTP 500 ($1)" >&2; exit 1; }
if [[ ${2:-} == --jq ]]; then jq -r "$3" "$file"; else cat "$file"; fi
GH
chmod +x "$tmp/bin/gh"

COMMIT=commits_$MERGE HEAD_COMMIT=commits_$HEAD PULL=pulls_7
COMPARE=compare_$BEFORE...$HEAD
EVENTS=issues_7_events_per_page_100
SIBLINGS=pulls_state_all_per_page_100_head_o_3Afeat_2Fx
RUNS=actions_workflows_ci.yml_runs_event_pull_request_head_sha_${HEAD}_per_page_100
JOBS=actions_runs_9_jobs_filter_all_per_page_100

fixtures() {
  export FIXTURES=$tmp/fixtures
  rm -rf "${FIXTURES:?}"
  mkdir "$FIXTURES"
  cd "$FIXTURES"
  jq -n --arg p "$BEFORE" --arg h "$HEAD" --arg t "$TREE" \
    '{parents: [{sha: $p}, {sha: $h}], commit: {tree: {sha: $t}, message: "Merge pull request #7 from o/feat/x\n\nbody"}}' > "$COMMIT"
  jq -n --arg t "$TREE" '{commit: {tree: {sha: $t}}}' > "$HEAD_COMMIT"
  jq -n --arg m "$MERGE" --arg h "$HEAD" \
    '{merged: true, merge_commit_sha: $m, base: {ref: "develop"}, head: {sha: $h, ref: "feat/x", repo: {full_name: "o/r", owner: {login: "o"}}}}' > "$PULL"
  jq -n --arg b "$BEFORE" '{merge_base_commit: {sha: $b}, files: [{filename: "app/src/main/A.kt"}]}' > "$COMPARE"
  echo '[{"event": "merged"}]' > "$EVENTS"
  echo '[{"base": {"ref": "develop"}}]' > "$SIBLINGS"
  jq -n --arg h "$HEAD" '{workflow_runs: [{id: 9, path: ".github/workflows/ci.yml", event: "pull_request",
    head_sha: $h, head_branch: "feat/x", head_repository: {full_name: "o/r"}, status: "completed", conclusion: "success", run_attempt: 1}]}' > "$RUNS"
  jq -n --arg h "$HEAD" '
    def job($name; $steps): {name: $name, conclusion: "success", head_sha: $h, run_attempt: 1,
      steps: ($steps | map({name: ., conclusion: "success"}))};
    {jobs: [
      (job("Find a verified run"; []) | .conclusion = "skipped"),
      job("Lint"; ["Run lint"]),
      ("app-libre", "app-playstore", "ime-debug", "ime-release", "others" | job("Unit Tests (\(.))"; ["Run unit tests"])),
      job("Debug Build"; ["Assemble debug APK (includes license report via Gradle dependency)",
        "Check default Whisper library is ARMv8.0 only"]),
      job("Unit Tests + Debug Build"; ["Check that every job succeeded"])]}' > "$JOBS"
}

# check <reuse|full> <expected reason> <description>, on the current fixtures
check() {
  local out status=0 output=$tmp/output
  : > "$output"
  out=$(PATH="$tmp/bin:$PATH" REPO=o/r EVENT=${EVENT:-push} REF=${REF:-refs/heads/develop} \
    BEFORE=$BEFORE SHA=$MERGE GITHUB_OUTPUT=$output "$script" 2> /dev/null) || status=$?
  local want=""
  [[ $1 != reuse ]] || want="run_url=https://github.com/o/r/actions/runs/9"
  if [[ $status == 0 && $out == *"$2"* && $(cat "$output") == "$want" ]]; then
    echo "ok   $3"
  else
    echo "FAIL $3: exit $status, '$out', output '$(cat "$output")'"
    failures=$((failures + 1))
  fi
}

# case <expected reason> <description> <file> <jq edit>: one changed fact must give a full run
case_full() {
  fixtures
  jq "$4" "$3" > edited
  mv edited "$3"
  check full "$1" "$2"
}

fixtures
check reuse "Reuse: PR #7" "same tree, green PR run"
jq '.commit.message = "feat: x (#7)"' "$COMMIT" > edited && mv edited "$COMMIT"
check reuse "Reuse: PR #7" "squash merge"

fixtures
REF=refs/heads/main check full "only a push to develop" "push to main"
EVENT=schedule check full "only a push to develop" "scheduled run"
EVENT=pull_request check full "only a push to develop" "pull request"

for file in "$COMMIT" "$HEAD_COMMIT" "$PULL" "$COMPARE" "$EVENTS" "$SIBLINGS" "$RUNS" "$JOBS"; do
  fixtures
  rm "$file"
  check full "Full run: cannot" "API error on ${file%%_*}"
  fixtures
  echo '{"message": "oops"}' > "$file"
  check full "Full run: " "unexpected answer on ${file%%_*}"
  fixtures
  echo '<html>' > "$file"
  check full "Full run: " "not JSON on ${file%%_*}"
done

case_full "more than one merge" "push of several commits" "$COMMIT" '.parents[0].sha = "x"'
case_full "no merged PR" "direct push" "$COMMIT" '.commit.message = "fix #7"'
case_full "was not merged" "message names another PR" "$PULL" '.merge_commit_sha = "x"'
case_full "was not merged" "PR not merged" "$PULL" '.merged = false'
case_full "was not merged" "PR merged into another branch" "$PULL" '.base.ref = "main"'
case_full "repository of PR #7 is gone" "deleted fork" "$PULL" '.head.repo = null'
case_full "is not the tree" "different trees" "$HEAD_COMMIT" '.commit.tree.sha = "x"'
case_full "did not hold the last develop" "PR behind develop" "$COMPARE" '.merge_base_commit.sha = "x"'
case_full "may be cut" "too many files" "$COMPARE" '.files = [range(300) | {filename: "a\(.)"}]'
for file in build.gradle.kts app/build.gradle.kts settings.gradle.kts gradle.properties gradlew \
  gradle/libs.versions.toml gradle/wrapper/gradle-wrapper.properties .gitmodules third_party/whisper.cpp \
  .github/workflows/ci.yml .github/scripts/find-verified-run.sh; do
  case_full "changes the build" "$file changed" "$COMPARE" ".files += [{filename: \"$file\"}]"
done
case_full "changes the build" "build file renamed" "$COMPARE" '.files[0].previous_filename = "ime/build.gradle.kts"'
case_full "base of PR #7 was changed" "PR retargeted" "$EVENTS" '. + [{event: "base_ref_changed"}]'
case_full "has had another PR" "second PR to main" "$SIBLINGS" '. + [{base: {ref: "main"}}]'
case_full "has had another PR" "second PR, maybe retargeted" "$SIBLINGS" '. + .'
none="no complete green"
case_full "$none" "no run" "$RUNS" '.workflow_runs = []'
case_full "$none" "another workflow" "$RUNS" '.workflow_runs[0].path = ".github/workflows/x.yml"'
case_full "$none" "another event" "$RUNS" '.workflow_runs[0].event = "push"'
case_full "$none" "another commit" "$RUNS" '.workflow_runs[0].head_sha = "x"'
case_full "$none" "another branch" "$RUNS" '.workflow_runs[0].head_branch = "x"'
case_full "$none" "another repository" "$RUNS" '.workflow_runs[0].head_repository.full_name = "fork/r"'
case_full "$none" "red run" "$RUNS" '.workflow_runs[0].conclusion = "failure"'
case_full "$none" "run in progress" "$RUNS" '.workflow_runs[0].status = "in_progress"'
case_full "$none" "re-run" "$RUNS" '.workflow_runs[0].run_attempt = 2'
for job in Lint "Unit Tests ("{app-libre,app-playstore,ime-debug,ime-release,others}")" "Debug Build" "Unit Tests + Debug Build"; do
  this="(.jobs[] | select(.name == \"$job\"))"
  case_full "$none" "$job: missing" "$JOBS" "del$this"
  for conclusion in skipped failure cancelled; do
    case_full "$none" "$job: $conclusion" "$JOBS" "$this.conclusion = \"$conclusion\""
  done
  case_full "$none" "$job: step skipped" "$JOBS" "$this.steps[0].conclusion = \"skipped\""
  case_full "$none" "$job: no step" "$JOBS" "$this.steps = []"
done
case_full "$none" "two jobs with the same name" "$JOBS" '.jobs += [.jobs[1]]'
case_full "$none" "job of another commit" "$JOBS" '.jobs[1].head_sha = "x"'
# What a push that itself reused a run looks like.
case_full "$none" "shortened run" "$JOBS" '.jobs |= [(.[] | select(.name == "Unit Tests + Debug Build")),
  ("Lint", "Unit Tests (${{ matrix.shard }})", "Debug Build" | {name: ., conclusion: "skipped", steps: []})]'

# Each step of REQUIRED_STEPS must be in its job in ci.yml. Otherwise, when a step moves to
# another job, no run would ever be reused and nothing would say so. The other way round, a
# shard that REQUIRED_STEPS does not name could be missing from a reused run.
ci_steps=$(awk '
  function step(name,  i, one) {
    if (!shards) { print job "\t" name; return }
    for (i = 1; i <= shards; i++) {
      one = job
      sub(/\$\{\{ matrix\.shard \}\}/, shard[i], one)
      print one "\t" name
    }
  }
  /^jobs:/ { jobs = 1 }
  !jobs { next }
  /^  [A-Za-z0-9_-]+:/ { job = ""; shards = 0 }
  /^    name: / { job = substr($0, 11) }
  /^        shard: \[ .* \]$/ { gsub(/^ *shard: \[ | \]$/, ""); shards = split($0, shard, /, */) }
  /^      - name: / { step(substr($0, 15)) }
  /^        name: / { step(substr($0, 15)) }
' "$workflow")
required=$(sed -n '/^REQUIRED_STEPS=/,/"$/p' "$script" | tail -n +2 | tr -d '"')
[[ -n $required ]] || { echo "FAIL REQUIRED_STEPS not found in the script"; failures=$((failures + 1)); }
# in_list <list> <expected line> <list name>
in_list() {
  if grep -qxF "$2" <<< "$1"; then
    echo "ok   $3: '${2#*$'\t'}' is in '${2%$'\t'*}'"
  else
    echo "FAIL $3: no step '${2#*$'\t'}' in job '${2%$'\t'*}', update REQUIRED_STEPS"
    failures=$((failures + 1))
  fi
}
while IFS= read -r line; do in_list "$ci_steps" "$line" ci.yml; done <<< "$required"
while IFS= read -r line; do in_list "$required" "$line" REQUIRED_STEPS; done < <(grep $'\tRun unit tests$' <<< "$ci_steps")

# The last step of ci.yml, played on the results of the jobs it needs.
final=$(sed -n '/^      - name: Check that every job succeeded$/,$p' "$workflow" | sed '1,/^        run: |$/d; s/^          //')
[[ -n $final ]] || { echo "FAIL ci.yml: final check not found"; failures=$((failures + 1)); }
# final <green|red> <reuse result> <run url> <lint, test and assemble results> [event] [ref]
final() {
  local got=green
  REUSE=$2 RUN_URL=$3 JOBS=$4 EVENT=${5:-push} REF=${6:-refs/heads/develop} \
    GITHUB_STEP_SUMMARY=/dev/null bash -e -c "$final" > /dev/null 2>&1 || got=red
  if [[ $got == "$1" ]]; then
    echo "ok   final check $1: reuse $2 '$3', jobs $4, ${5:-push} ${6:-}"
  else
    echo "FAIL final check $got instead of $1: reuse $2 '$3', jobs $4, ${5:-push} ${6:-}"
    failures=$((failures + 1))
  fi
}
ran="success success success" none="skipped skipped skipped" pr=refs/pull/7/merge
final green skipped "" "$ran" pull_request "$pr"
final green success "" "$ran"
final green failure "" "$ran"
final green success url "$none"
for bad in failure cancelled skipped; do
  for jobs in "$bad success success" "success $bad success" "success success $bad"; do
    final red skipped "" "$jobs" pull_request "$pr"
    final red success "" "$jobs"
    final red success url "$jobs"
  done
done
final red success url "failure skipped skipped"
final red success url "skipped cancelled skipped"
final red success "" "$none"
for result in failure cancelled skipped; do final red "$result" url "$none"; done
final red success url "$none" pull_request "$pr"
final red success url "$none" push refs/heads/main

[[ $failures == 0 ]] || { echo "$failures failed"; exit 1; }
