#!/bin/bash
# The reference models' 20,000-case runs (-Plong-running):
#   tools/long-running.sh [classes]   every specification (about 18 minutes on the pom's forks), or the classes named
#                                     (a -Dtest list: CorporateTaxComparisonTest,PayrollModelComparisonTest)
#   --record (before the classes)     the classes run given new budgets, in place of checking them
#   tools/long-running.sh --list [base]   the specifications a change since base reaches (default: the upstream branch,
#                                     else origin/main), working tree included, to pick 20,000-case runs. Reached: a
#                                     specification whose files changed, or whose engine imports a main package that
#                                     depends, through the compiled classes (jdeps), on a changed one; a specification
#                                     importing another reached one too, the shared models beneath common.specification
#                                     followed as the specifications that import them. The application's wiring (app)
#                                     isn't followed.
# Each specification class run is held to its budget (src/test/resources/specification/budgets.txt, seconds at 20,000
# cases on the pom's forks): one past it, or with none, fails the run, named. A budget is 1.25 times the class's time,
# at least 10 s (a short class's time is mostly its JVM's noise), and recorded again when a model's cases change.
# NO_COMPILE=1: the classes are compiled already (tools/check.sh did it), so no Maven run to find out.
set -euo pipefail
cd "$(dirname "$0")/.."

list=false
record=false
base=''
tests='com.jagsits.financial.**.specification.*Test'
case "${1:-}" in
  --list) list=true; base="${2:-}" ;;
  --record) record=true; [ -z "${2:-}" ] || tests="$2" ;;
  '') ;;
  *) tests="$1" ;;
esac
if $list; then
  # The upstream branch, or origin/main for a worktree's branch that has none; a base that doesn't resolve fails.
  [ -n "$base" ] || base=$(git rev-parse --abbrev-ref --symbolic-full-name '@{u}' 2>/dev/null || echo origin/main)
  git rev-parse --verify --quiet "$base^{commit}" > /dev/null || { echo "long-running: no $base to compare with" >&2; exit 1; }
fi

[ -n "${NO_COMPILE:-}" ] || ./mvnw -q -Dspotless.apply.skip=true test-compile
if $list; then
  changed=$( { git diff --name-only "$base"...HEAD; git diff --name-only HEAD; git ls-files --others --exclude-standard; } | sort -u)
  graph=$(jdeps -verbose:package -e 'com\.jagsits\..*' target/classes 2>/dev/null | grep -- '->' || true)
  tests=$(python3 - "$changed" "$graph" <<'PY'
import os, re, sys
changed = [p for p in sys.argv[1].split('\n') if p]
users = {}  # package -> packages that depend on it
for line in sys.argv[2].split('\n'):
    parts = line.split()
    if len(parts) >= 3 and parts[1] == '->' and parts[0] != parts[2]:
        users.setdefault(parts[2], set()).add(parts[0])

def package(path, root):
    return os.path.dirname(path[len(root):]).replace('/', '.')

main = {package(p, 'src/main/java/') for p in changed if p.startswith('src/main/java/') and p.endswith('.java')}
reached, todo = set(main), list(main)
while todo:
    for user in users.get(todo.pop(), ()):
        if user not in reached:
            reached.add(user)
            todo.append(user)

specs = {}
for root, _, files in os.walk('src/test/java'):
    # A specification's own package, or a shared one beneath common.specification its specifications import.
    if 'specification' in root.split(os.sep):
        imports = set()
        for f in files:
            if f.endswith('.java'):
                for m in re.finditer(r'^import (?:static )?(com\.jagsits\.financial\.[\w.]+);', open(os.path.join(root, f)).read(), re.M):
                    segments = m.group(1).split('.')
                    while segments and not segments[-1][0].islower():
                        segments.pop()
                    if segments[:4] != ['com', 'jagsits', 'financial', 'app']:
                        imports.add('.'.join(segments))
        specs[package(root + '/x', 'src/test/java/')] = imports

def own(path):
    for prefix in ('src/test/java/', 'src/test/resources/'):
        if path.startswith(prefix):
            p = package(path, prefix)
            if p in specs:
                return p

chosen = {s for s, imports in specs.items() if imports & reached} | {s for s in map(own, changed) if s}
grown = True
while grown:
    more = {s for s, imports in specs.items() if s not in chosen and imports & chosen}
    chosen |= more
    grown = bool(more)
print(','.join(f'{s}.*Test' for s in sorted(chosen) if s.endswith('.specification')))
PY
)
  if [ -z "$tests" ]; then
    echo "no model reached since $base"
  else
    echo "$tests" | tr ',' '\n'
  fi
  exit 0
fi
mkdir -p target
started=target/.long-running-started
touch "$started"
status=0
./mvnw -q -Dspotless.apply.skip=true test -Plong-running -Dtest="$tests" || status=$?
budgets=src/test/resources/specification/budgets.txt
python3 - "$record" "$started" "$budgets" <<'PY' || status=1
import glob, math, os, sys
import xml.etree.ElementTree as ET
record, started, path = sys.argv[1] == 'true', sys.argv[2], sys.argv[3]
since = os.path.getmtime(started)
times = {}
for report in glob.glob('target/surefire-reports/TEST-*.xml'):
    if os.path.getmtime(report) >= since:
        suite = ET.parse(report).getroot()
        if '.specification.' in suite.get('name'):
            times[suite.get('name').rsplit('.', 1)[1]] = float(suite.get('time').replace(',', ''))
header, budgets = [], {}
for line in open(path).read().splitlines():
    if line.startswith('#') or not line.strip():
        header.append(line)
    else:
        name, seconds = line.split()
        budgets[name] = float(seconds)
if record:
    for name, seconds in times.items():
        budgets[name] = max(math.ceil(seconds * 1.25), 10)
    with open(path, 'w') as f:
        f.write('\n'.join(header + [f'{n} {budgets[n]:g}' for n in sorted(budgets)]) + '\n')
    print(f'budgets: {len(times)} recorded in {path}')
    sys.exit(0)
over = [f'  {n}: {t:.0f} s, budget {budgets[n]:g} s' for n, t in sorted(times.items()) if n in budgets and t > budgets[n]]
none = [f'  {n}: {t:.0f} s, no budget' for n, t in sorted(times.items()) if n not in budgets]
if over or none:
    print(f'budgets: past their budget ({path}; a slower run is a regression to find, docs/performance.md):', *over, *none,
          sep='\n', file=sys.stderr)
    sys.exit(1)
print(f'budgets: {len(times)} classes within their budgets')
PY
exit "$status"
