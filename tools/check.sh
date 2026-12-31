#!/bin/bash
# The checks to run before a push, until CI runs them.
#   tools/check.sh               diff-aware pre-push check: always runs formatting (Spotless and Markdown) and
#                                Error Prone / NullAway / structural rule checks when needed ("the Fast Floor"), and
#                                scopes tests, JaCoCo gates, counts.sh verify, OpenApiSpecTest, pages, and CLI checks
#                                to what changed since the upstream branch (or the last passed check commit, when a
#                                follow-up commit changed only part of the branch).
#   tools/check.sh --full        forces every step: formats, re-records commands.tsv, whole suite (every specification
#                                at 100 cases), all JaCoCo >= 95% gates, counts.sh verify against baseline, and frontend
#                                checks (lint, Vitest, vue-tsc + Vite build).
#   tools/check.sh --dry-run     prints the detected scope and what would run without running Maven.
#   tools/check.sh --refactor    also the plan dumps, compared with the last pushed commit's (tools/dumps/compare.sh):
#                                for a change meant to keep results identical. BASE_REF=<commit> compares with another.
#   tools/check.sh --long        also every model's 20,000-case run, each class held to its budget (tools/long-running.sh,
#                                about 18 minutes): when a model or a rule lands. It covers every specification, so the
#                                tests leave them out of their own 100-case run.
#   tools/check.sh --long-affected  also the 20,000-case runs of only the specifications reached by changes since the
#                                upstream branch (tools/long-running.sh --list), leaving those out of the 100-case run.
#   tools/check.sh --rerun       after a failed run, only what failed: the step it stopped at, its failed test classes
#                                alone (a test step) or the step again (the counts, the dumps, the pages), then the steps
#                                it never reached; the flags are the failed run's. Passing, the branch is checked.
#   tools/check.sh --cli         also CfoScriptTest (invokes src/main/dist/bin/cfo via curl against localhost; runs
#                                on its own whenever bin/cfo, commands.tsv, or CfoScriptTest differ from upstream).
#   tools/check.sh --pages       also the frontend lint (tools/pages/lint.mjs), Vitest suite, and production build
#                                (vue-tsc + Vite; runs on its own whenever frontend/ or tools/pages/ differ from
#                                upstream; when only frontend/ changed, Java/Maven steps are skipped).
# Flags combine. The dumps' baseline is BASE_REF's (default: the upstream branch; tools/dumps/compare.sh base <ref>).
# One compile first; the steps then run one after another (a Maven run each), never side by side: each run's test JVMs
# (the pom's forkCount) take the machine.
set -euo pipefail
cd "$(dirname "$0")/.."

if [ -z "${JAVA_HOME:-}" ] && ! java -version >/dev/null 2>&1; then
  if [ -f .sdkmanrc ]; then
    sdk_java=$(sed -n 's/^java=//p' .sdkmanrc | head -n1 | tr -d '[:space:]')
    if [ -n "$sdk_java" ] && [ -x "$HOME/.sdkman/candidates/java/$sdk_java/bin/java" ]; then
      export JAVA_HOME="$HOME/.sdkman/candidates/java/$sdk_java"
      export PATH="$JAVA_HOME/bin:$PATH"
    fi
  fi
fi

if ! command -v node >/dev/null 2>&1 && [ -x /opt/homebrew/bin/node ]; then
  export PATH="/opt/homebrew/bin:$PATH"
fi

refactor=false
long=false
long_affected=false
pages=false
cli=false
full=false
dry_run=false
rerun=false
state=target/check-failed
for arg in "$@"; do
  case "$arg" in
    --refactor) refactor=true ;;
    --long) long=true ;;
    --long-affected) long_affected=true ;;
    --pages) pages=true ;;
    --cli) cli=true ;;
    --full) full=true ;;
    --dry-run) dry_run=true ;;
    --rerun) rerun=true ;;
    *) echo "usage: $0 [--full] [--dry-run] [--refactor] [--long|--long-affected] [--pages] [--cli] | --rerun" >&2; exit 2 ;;
  esac
done

# What the branch is checked against: its upstream, or origin/main for a worktree's branch that has none.
upstream=$(git rev-parse --abbrev-ref --symbolic-full-name '@{u}' 2>/dev/null || echo origin/main)
git rev-parse --verify --quiet "$upstream^{commit}" > /dev/null || { echo "check: no $upstream to check against" >&2; exit 1; }
current_mb=$(git merge-base "$upstream" HEAD)

# A rerun takes the failed run's flags and starts at the step it stopped at, with the test classes that failed there.
from=0
failed=''
scope_base="$upstream"
if $rerun; then
  [ -f "$state" ] || { echo "check: no failed run to rerun ($state)" >&2; exit 1; }
  # shellcheck disable=SC1090
  source "$state"
  echo "== rerun from step $from${failed:+ ($failed)}"
else
  passed_file=target/check-passed
  if ! $full && [ -f "$passed_file" ]; then
    checked_commit=$(sed -n '2p' "$passed_file")
    checked_mb=$(sed -n '3p' "$passed_file")
    checked_flags=$(sed -n '4p' "$passed_file")
    if [ -n "$checked_commit" ] && [ "$checked_mb" = "$current_mb" ] \
      && git cat-file -e "$checked_commit^{commit}" 2>/dev/null \
      && git merge-base --is-ancestor "$checked_commit" HEAD; then
      missing_flag=false
      prev_refactor=false; prev_long=false; prev_long_affected=false; prev_pages=false; prev_cli=false
      for kv in $checked_flags; do
        case "$kv" in
          refactor=*) prev_refactor="${kv#*=}" ;;
          long=*) prev_long="${kv#*=}" ;;
          long_affected=*) prev_long_affected="${kv#*=}" ;;
          pages=*) prev_pages="${kv#*=}" ;;
          cli=*) prev_cli="${kv#*=}" ;;
        esac
      done
      $refactor && ! $prev_refactor && missing_flag=true
      $long && ! $prev_long && missing_flag=true
      $long_affected && ! $prev_long_affected && missing_flag=true
      $pages && ! $prev_pages && missing_flag=true
      $cli && ! $prev_cli && missing_flag=true
      if ! $missing_flag; then
        if ! $dry_run \
          && [ -z "$(git status --porcelain --untracked-files=no)" ] \
          && [ -z "$(git ls-files --others --exclude-standard)" ] \
          && git diff --quiet "$checked_commit" HEAD; then
          echo "== already checked at $(git rev-parse --short HEAD) (use --full to re-run)"
          exit 0
        fi
        scope_base="$checked_commit"
      fi
    fi
  fi
fi

if $dry_run; then
  dry_args=(--base "$scope_base" --phase post --dry-run --format human)
  $full && dry_args+=(--full)
  python3 tools/check-scope.py "${dry_args[@]}"
  exit 0
fi

step=0
started=''
# Where a run stopped, and the classes whose reports failed since that step began, for --rerun.
record_failure() {
  local classes=''
  if [ -n "$started" ] && [ -d target/surefire-reports ]; then
    classes=$(find target/surefire-reports -name '*.txt' -newer "$started" -print0 2>/dev/null \
      | xargs -0 grep -lE '<<< (FAILURE|ERROR)!' 2>/dev/null | xargs -n1 basename 2>/dev/null | sed 's/\.txt$//' \
      | paste -sd, - || true)
  fi
  mkdir -p target
  {
    echo "refactor=$refactor long=$long long_affected=$long_affected pages=$pages cli=$cli full=$full"
    echo "from=$step"
    echo "failed='$classes'"
    echo "scope_base='$scope_base'"
  } > "$state"
  echo "check: stopped at step $step${classes:+ ($classes)}; tools/check.sh --rerun runs only that, then the rest" >&2
}
trap 'record_failure' ERR

# Whether step n runs: every step on a full run; on a rerun the failed one and those after it.
runs() {
  step=$1
  mkdir -p target
  started=target/.check-step
  touch "$started"
  [ "$step" -ge "$from" ]
}
# The failed classes alone at the step a rerun starts at, else what the step runs.
only_failed() {
  [ "$step" -eq "$from" ] && [ -n "$failed" ]
}

# What the formatters and OpenApiSpecTest rewrite, the build's own outputs, never a hand's: what they change of the
# files the tree had clean is committed on its own, so neither stops a check (CI checks them: spotless:check,
# -Dmarkdown.mode=check, commands.tsv).
dirty_before=$(git diff --name-only HEAD | sort)
commit_generated() {
  local generated
  generated=$(comm -13 <(echo "$dirty_before") <(git diff --name-only HEAD | sort) | grep . || true)
  [ -n "$generated" ] || return 0
  local current
  current=$(git branch --show-current)
  if [ "$(git rev-parse --show-toplevel)" != "$(git worktree list --porcelain | sed -n '1s/^worktree //p')" ] \
    && [ -n "$current" ] && [ "$current" != main ]; then
    echo "check: committing what the formatters and the snapshots rewrote:"
    echo "$generated" | sed 's/^/  /'
    # shellcheck disable=SC2086
    git commit -q -m "Formatted, and the generated snapshots re-recorded (tools/check.sh)" -- $generated
  else
    echo "check: the formatters and the snapshots rewrote these, left uncommitted (the main checkout's):" >&2
    echo "$generated" | sed 's/^/  /' >&2
  fi
}

pre_args=(--base "$scope_base" --phase pre --format shell)
$full && pre_args+=(--full)
eval "$(python3 tools/check-scope.py "${pre_args[@]}")"
case "$step0_mode" in
  none)
    ;;
  format)
    echo "== format (Spotless and Markdown)"
    ./mvnw -q process-sources
    ;;
  format-md)
    echo "== format (Markdown)"
    mkdir -p target
    flexmark_ver=$(sed -n 's/.*<flexmark\.version>\([^<]*\)<\/flexmark\.version>.*/\1/p' pom.xml | head -n1)
    flexmark_cp=""
    if [ -n "$flexmark_ver" ] \
      && [ -f "$HOME/.m2/repository/com/vladsch/flexmark/flexmark/${flexmark_ver}/flexmark-${flexmark_ver}.jar" ]; then
      flexmark_cp=$(find "$HOME/.m2/repository/com/vladsch/flexmark" -name "*-${flexmark_ver}.jar" 2>/dev/null | paste -sd: -)
    fi
    if [ -n "$flexmark_cp" ]; then
      java -cp "$flexmark_cp" tools/markdown/MarkdownFormat.java apply .
    else
      ./mvnw -q -Dspotless.apply.skip=true process-sources
    fi
    ;;
  compile)
    echo "== format and compile (Error Prone, NullAway)"
    ./mvnw -q test-compile
    ;;
  openapi)
    # commands.tsv in the compile's own Maven run, before any test reads it: the guide's operations and
    # SourcesController read commands.tsv as written, so it can't join the tests' run, whose forks take the classes
    # in no set order.
    echo "== format, compile, and commands.tsv"
    ./mvnw -q -DforkCount=1 test -Dtest=com.jagsits.financial.app.openapi.OpenApiSpecTest -Dopenapi.update=true
    openapi_ts=""
    if [ -x frontend/node_modules/.bin/openapi-typescript ]; then
      openapi_ts="frontend/node_modules/.bin/openapi-typescript"
    else
      common_root="$(dirname "$(git rev-parse --git-common-dir)")"
      if [ -x "$common_root/frontend/node_modules/.bin/openapi-typescript" ]; then
        openapi_ts="$common_root/frontend/node_modules/.bin/openapi-typescript"
      fi
    fi
    if [ -f target/openapi.json ] && [ -n "$openapi_ts" ]; then
      echo "== sync frontend/src/api/schema.d.ts"
      "$openapi_ts" target/openapi.json -o frontend/src/api/schema.d.ts --silent
      if ! git diff --quiet -- frontend/src/api/schema.d.ts; then
        pages=true
      fi
    fi
    ;;
esac
commit_generated
dirty_before=$(git diff --name-only HEAD | sort)

post_args=(--base "$scope_base" --phase post --format shell)
$full && post_args+=(--full)
eval "$(python3 tools/check-scope.py "${post_args[@]}")"
printf '%s\n' "$check_plan_summary"
$auto_pages && pages=true
$full && pages=true
$auto_cli && cli=true

if [ "${#syntax_sh[@]}" -gt 0 ]; then
  echo "== syntax: ${syntax_sh[*]}"
  bash -n "${syntax_sh[@]}"
fi
if [ "${#syntax_py[@]}" -gt 0 ]; then
  echo "== syntax: ${syntax_py[*]}"
  python3 -m py_compile "${syntax_py[@]}"
fi
if [ "${#syntax_mjs[@]}" -gt 0 ]; then
  echo "== syntax: ${syntax_mjs[*]}"
  for f in "${syntax_mjs[@]}"; do
    node --check "$f"
  done
fi
if $run_tool_tests; then
  echo "== tool unit tests"
  python3 -m unittest discover -s tools -p 'test_*.py' -v
fi

affected_long=''
if $long_affected && ! $long; then
  listed=$(NO_COMPILE=1 tools/long-running.sh --list "$scope_base")
  if [ "$listed" != "no model reached since $scope_base" ]; then
    affected_long=$(echo "$listed" | paste -sd, -)
  fi
fi

# The classes are compiled, so what follows only runs them (tools/long-running.sh takes NO_COMPILE).
tests_status=0
if runs 1 && only_failed; then
  echo "== tests: the failed classes"
  ./mvnw -q -Dspotless.apply.skip=true -Dexec.skip=true test -Dtest="$failed" || tests_status=$?
elif runs 1 && [ "$test_mode" = full ]; then
  echo "== tests (full suite)"
  # The whole suite, every specification at 100 cases.
  # With --long, no specification at 100: the long run takes every one at 20,000.
  # With --long-affected, the reached specifications leave the 100-case pass for step 5's 20,000-case run.
  # OpenApiSpecTest ran in the compile's run, which updated commands.tsv.
  # CfoScriptTest curls localhost (blocked in sandbox); runs when bin/cfo, commands.tsv, or CfoScriptTest changed, or --cli.
  excluded='com.jagsits.financial.app.openapi.OpenApiSpecTest'
  $cli || excluded="$excluded,com.jagsits.financial.app.CfoScriptTest"
  $long && excluded="$excluded,com.jagsits.financial.**.specification.*Test"
  [ -n "$affected_long" ] && excluded="$excluded,$affected_long"
  ./mvnw -q -Dspotless.apply.skip=true -Dexec.skip=true test -Dtest="$(echo "$excluded" | sed 's/^/!/; s/,/,!/g')" || tests_status=$?
elif runs 1 && [ "$test_mode" = selected ]; then
  test_list="$selected_tests"
  if $cli; then
    test_list="${test_list:+$test_list,}com.jagsits.financial.app.CfoScriptTest"
  fi
  if $long || [ -n "$affected_long" ]; then
    test_list=$(python3 - "$test_list" "$long" "$affected_long" <<'PY'
import fnmatch, sys
tests = [t for t in sys.argv[1].split(',') if t]
drop_all_specs = sys.argv[2] == 'true'
patterns = [p for p in sys.argv[3].split(',') if p]
kept = []
for t in tests:
    if drop_all_specs and '.specification.' in t:
        continue
    if any(fnmatch.fnmatch(t, p.replace('.**.', '.*.').replace('**', '*')) for p in patterns):
        continue
    kept.append(t)
print(','.join(kept))
PY
    )
  fi
  if [ -n "$test_list" ]; then
    echo "== tests ($scope_tier)"
    extra_props=()
    [ -n "$scenarios_only" ] && extra_props+=("-Dscenarios.only=$scenarios_only")
    [ -n "$projections_only" ] && extra_props+=("-Dprojections.only=$projections_only")
    count=$(echo "$test_list" | tr ',' '\n' | wc -l | tr -d ' ')
    case "$test_list" in
      *ProjectionScenarioChecksTest*) fork_prop=() ;;
      *)
        if [ "$count" -le 4 ]; then
          fork_prop=(-DforkCount=1)
        else
          fork_prop=()
        fi
        ;;
    esac
    ./mvnw -q -Dspotless.apply.skip=true -Dexec.skip=true ${fork_prop[@]+"${fork_prop[@]}"} ${extra_props[@]+"${extra_props[@]}"} test -Dtest="$test_list" || tests_status=$?
  else
    echo "== tests: skipped (all selected specifications run at 20,000 cases in step 5)"
  fi
elif runs 1; then
  if $cli; then
    echo "== tests (CLI)"
    ./mvnw -q -Dspotless.apply.skip=true -Dexec.skip=true -DforkCount=1 test -Dtest=com.jagsits.financial.app.CfoScriptTest || tests_status=$?
  else
    echo "== tests: skipped ($scope_tier)"
  fi
fi
commit_generated
[ "$tests_status" -eq 0 ] || false

if runs 2; then
  case "$coverage_mode" in
    none)
      echo "== coverage gate: skipped ($scope_tier)"
      ;;
    selected)
      echo "== coverage gate ($coverage_calculators)"
      rm -rf target/jacoco-forks target/jacoco.exec target/site/jacoco/jacoco.xml
      ./mvnw -q -Dspotless.apply.skip=true -Dexec.skip=true -Pcoverage test jacoco:merge jacoco:report \
        -Dtest="$(python3 tools/coverage/verify.py --print-tests --calculators "$coverage_calculators")"
      python3 tools/coverage/verify.py --calculators "$coverage_calculators"
      ;;
    all)
      echo "== coverage gate (retired-model calculators >= 95% branch)"
      # Their fast non-Spring tests alone (coverage-gates.json), under JaCoCo in a run of their own: the agent on the
      # whole suite would slow every test for the few classes it gates.
      rm -rf target/jacoco-forks target/jacoco.exec target/site/jacoco/jacoco.xml
      ./mvnw -q -Dspotless.apply.skip=true -Dexec.skip=true -Pcoverage test jacoco:merge jacoco:report \
        -Dtest="$(python3 tools/coverage/verify.py --print-tests)"
      python3 tools/coverage/verify.py
      ;;
  esac
fi

if runs 3; then
  if $run_counts; then
    echo "== counts against the committed baseline"
    tools/benchmark/counts.sh verify
  else
    echo "== counts against the committed baseline: skipped ($scope_tier)"
  fi
fi

if runs 4 && $refactor; then
  ref="${BASE_REF:-$upstream}"
  echo "== plan dumps against $(git rev-parse --short "$ref")"
  tools/dumps/compare.sh base "$ref" > /dev/null
  tools/dumps/compare.sh check
fi

if runs 5 && ($long || $long_affected); then
  if only_failed; then
    echo "== the failed models' 20,000-case runs"
    NO_COMPILE=1 tools/long-running.sh "$failed"
  elif $long; then
    echo "== every model's 20,000-case run, against its budgets"
    NO_COMPILE=1 tools/long-running.sh
  elif [ -n "$affected_long" ]; then
    echo "== affected models' 20,000-case runs ($affected_long)"
    NO_COMPILE=1 tools/long-running.sh "$affected_long"
  else
    echo "== affected models' 20,000-case runs: none reached since $scope_base"
  fi
fi

if runs 6 && $pages; then
  echo "== pages"
  node tools/pages/lint.mjs
  node --test tools/pages/lint.test.mjs
  [ -d frontend/node_modules ] || npm --prefix frontend ci
  npm --prefix frontend test
  npm --prefix frontend run build
fi

if [ -z "$(git status --porcelain --untracked-files=no)" ] && [ -z "$(git ls-files --others --exclude-standard)" ]; then
  mkdir -p target
  # What the branch adds, the commit checked, the merge-base against upstream, and the flags used:
  # tools/push.sh checks line 1, and incremental runs of tools/check.sh use lines 2-4.
  {
    git diff "$(git merge-base origin/main HEAD 2>/dev/null || echo "$current_mb")" HEAD | shasum -a 256
    git rev-parse HEAD
    echo "$current_mb"
    echo "full=$full refactor=$refactor long=$long long_affected=$long_affected pages=$pages cli=$cli"
  } > target/check-passed
fi

rm -f "$state"
echo "== all checks passed"
