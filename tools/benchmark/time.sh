#!/bin/bash
# The timed comparison, once at the end of a batch of changes (src/test/.../ProjectionBenchmarkTest): the working tree
# against BASE_REF (default HEAD, so the uncommitted batch), run in turn, ROUNDS times (default 2) since the machine
# drifts 10-20%; never against timings taken earlier. On a quiet machine.
#   tools/benchmark/time.sh [cases]    cases: a comma list of BenchmarkCase labels, all by default
# The base is a temporary worktree of BASE_REF, with the git-ignored local plan copied in.
set -euo pipefail
cd "$(dirname "$0")/../.."
ref="${BASE_REF:-HEAD}"
rounds="${ROUNDS:-2}"
cases="${1:-}"
base=$(mktemp -d)
trap 'git worktree remove --force "$base" >/dev/null 2>&1 || true' EXIT
git worktree add --detach --quiet "$base" "$ref"
if [ -f plans/local-plan.json ]; then
  mkdir -p "$base/plans"
  cp plans/local-plan.json "$base/plans/"
fi
mkdir -p target/benchmark
out=target/benchmark/time.txt
: > "$out"
run() {
  local side=$1 dir=$2 log
  log=$(mktemp)
  if ! (cd "$dir" && ./mvnw -q test -Pbenchmark -Dtest=ProjectionBenchmarkTest -Dbenchmark.plans="$cases") > "$log" 2>&1; then
    tail -40 "$log"; exit 1
  fi
  grep -E '^(BENCHMARK|OUTCOME|SEARCH|STRESS)' "$log" | sed "s/^/$side /" >> "$out"
  rm -f "$log"
}
for ((i = 1; i <= rounds; i++)); do
  echo "round $i of $rounds" >&2
  run base "$base"
  run change .
done
# Not exec: the EXIT trap above must still remove the base worktree.
python3 - "$out" <<'EOF'
import sys
from collections import defaultdict

medians = defaultdict(lambda: defaultdict(list))
for line in open(sys.argv[1]):
    side, kind, case, _, median, *_ = line.split()
    medians[(kind, case)][side].append(int(median))
print(f'{"":30} {"base (ms)":>20}   {"change (ms)":>20}')
for (kind, case), sides in medians.items():
    show = lambda side: ' '.join(f'{m:5}' for m in sides[side])
    print(f'{kind:9} {case:20} {show("base"):>20}   {show("change"):>20}')
EOF
