#!/bin/bash
# What a change costs in calls and allocation, without timing (src/test/.../ProjectionCountsTest): seconds, no drift.
#   tools/benchmark/counts.sh base [cases]    before the change: save the counts (target/benchmark/base.txt)
#   tools/benchmark/counts.sh check [cases]   after it: count again and diff with the base
#   tools/benchmark/counts.sh verify          every case but the local plan against the committed baseline
#                                             (src/test/resources/benchmark/counts.txt): fails when a case allocates
#                                             more than 5% more or less, or a bean's calls move more than 5% (and 10);
#                                             tools/check.sh runs it, so a change of cost is seen in the commit making it
#   tools/benchmark/counts.sh baseline        writes that baseline, in the commit that changes the cost, with its reason
# cases: a comma list of BenchmarkCase labels (large-family, local, search, stress); all by default. Calls are exact:
# every one that changed is listed. Allocation is the least of a few warm runs without escape analysis, so every
# allocation the code makes counts whatever the JIT made of it: steady to 0.1% between identical runs, so a change
# within 0.2% is reported as noise.
set -euo pipefail
cd "$(dirname "$0")/../.."
# The committed baseline's cases: every one but the git-ignored local plan.
COMMITTED=src/test/resources/benchmark/counts.txt
COMMITTED_CASES=large-family,corporate-couple-june,search,stress
case "${1:-}" in
  base|check) label=$1; cases="${2:-}" ;;
  verify|baseline) label=$1; cases=$COMMITTED_CASES ;;
  *) echo "usage: $0 base|check [cases] | verify | baseline" >&2; exit 2 ;;
esac
# verify's gate is 5%: a search's or stress case's one warm-up and one measured run are within 0.03% of the least of
# three after two, and a plan's within 0.07% of the least of five after twenty, at a fraction of the time
# (2026-12-07); base and check keep the defaults, for the 0.2% a change is told from noise by.
runs=()
case "$label" in
  verify|baseline) runs=(-Dcounts.searchWarmUp=1 -Dcounts.searchRuns=1 -Dcounts.warmUp=1 -Dcounts.runs=1) ;;
esac
mkdir -p target/benchmark
log="target/benchmark/$label.log"
if ! ./mvnw -q test -Pbenchmark -Dtest=ProjectionCountsTest -DargLine=-XX:-DoEscapeAnalysis -Dbenchmark.plans="$cases" ${runs[@]+"${runs[@]}"} > "$log" 2>&1; then
  tail -40 "$log"; exit 1
fi
grep -E '^(ALLOC|CALLS)' "$log" > "target/benchmark/$label.txt"
if [ "$label" = base ]; then
  grep '^ALLOC' target/benchmark/base.txt
  exit 0
fi
if [ "$label" = baseline ]; then
  cp target/benchmark/baseline.txt "$COMMITTED"
  grep '^ALLOC' "$COMMITTED"
  exit 0
fi
if [ "$label" = verify ]; then
  base=$COMMITTED
  limit=0.05
else
  base=target/benchmark/base.txt
  limit=none
fi
[ -f "$base" ] || { echo "no base: run $0 base (or baseline) first" >&2; exit 1; }
python3 - "$base" "target/benchmark/$label.txt" "$limit" <<'EOF'
import sys

NOISE = 0.002
# verify's limit: a change of cost past it fails, to be committed with a new baseline and its reason.
LIMIT = None if sys.argv[3] == 'none' else float(sys.argv[3])
CALLS_FLOOR = 10
over = []

def load(path):
    alloc, calls = {}, {}
    for line in open(path):
        kind, case, rest = line.split(None, 2)
        if kind == 'ALLOC':
            alloc[case] = int(rest.split()[0].replace(',', ''))
        else:
            name, count = rest.split()
            calls[(case, name)] = int(count)
    return alloc, calls

(base_alloc, base_calls), (alloc, calls) = load(sys.argv[1]), load(sys.argv[2])
for case in alloc:
    if case not in base_alloc:
        print(f'ALLOC  {case:20} not in the base')
        continue
    change = alloc[case] / base_alloc[case] - 1
    verdict = 'noise' if abs(change) <= NOISE else ('LESS' if change < 0 else 'MORE')
    if LIMIT is not None and abs(change) > LIMIT:
        verdict += ', past the baseline'
        over.append(case)
    print(f'ALLOC  {case:20} {base_alloc[case]:>15,} -> {alloc[case]:>15,}  {change:+7.1%}  {verdict}')
cases = set(alloc)
changed = [(k, base_calls.get(k, 0), calls.get(k, 0)) for k in sorted(set(base_calls) | set(calls))
           if k[0] in cases and base_calls.get(k, 0) != calls.get(k, 0)]
if not changed:
    print('CALLS  same')
for (case, name), before, after in changed:
    past = (LIMIT is not None and abs(after - before) > CALLS_FLOOR
            and abs(after - before) > LIMIT * max(before, 1))
    if past:
        over.append(f'{case} {name}')
    print(f'CALLS  {case:20} {name:60} {before:>8} -> {after:>8}{"  past the baseline" if past else ""}')
if over:
    print(f'\nthe cost moved past the committed baseline ({", ".join(over)}): if meant, run '
          f'tools/benchmark/counts.sh baseline and commit src/test/resources/benchmark/counts.txt with the reason')
    sys.exit(1)
EOF
