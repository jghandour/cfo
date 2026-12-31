#!/bin/bash
# Whole-plan check for changes meant to keep results identical (src/test/.../PlanDumpTest).
#   tools/dumps/compare.sh base             before the change: dump the plans as the baseline (target/dumps/base)
#   tools/dumps/compare.sh base <commit>    the baseline of another commit: its kept dumps, or else dumped from a
#                                           temporary worktree of it with the git-ignored local plan copied in
#   tools/dumps/compare.sh check            after it: dump again (target/dumps/current) and compare with the baseline
# A dump of a clean tree (nothing modified or untracked) is kept by commit and local plan, shared by every worktree
# (the repository's dumps/, the last three): a base of a commit already dumped, by base or by a check (a merge's check
# is the next merge's base), is copied, not run again.
# Compared as JSON, not bytes: numbers exactly (Decimal: 1.5 equals 1.50, and a cent never rounds away), objects by
# key, lists in order except the ones the API makes sets (SETS), whose order means nothing. A plan that differs is
# summarized by changed field (years' indexes left out), so an intended change can be told from an accident.
set -euo pipefail
cd "$(dirname "$0")/../.."
kept=$(git rev-parse --path-format=absolute --git-common-dir)/dumps

# The kept dumps' name for a commit with today's local plan.
key() {
  local plan=none
  [ -f plans/local-plan.json ] && plan=$(shasum plans/local-plan.json | cut -c1-12)
  echo "$(git rev-parse "$1^{commit}")-$plan"
}

# Keeps a clean tree's dump, the newest three in all.
keep() {
  [ -z "$(git status --porcelain)" ] || return 0
  local name
  name=$(key HEAD)
  [ -d "$kept/$name" ] && return 0
  mkdir -p "$kept"
  cp -R "$1" "$kept/$name.tmp.$$" && mv "$kept/$name.tmp.$$" "$kept/$name"
  ls -1t "$kept" | grep -v '\.tmp\.' | tail -n +4 | while read -r old; do rm -rf "${kept:?}/$old"; done
}

case "${1:-}" in
  base) label=base ;;
  check) label=current ;;
  *) echo "usage: $0 base [commit] | check" >&2; exit 2 ;;
esac
rm -rf "target/dumps/$label"
mkdir -p target/dumps
if [ "$label" = base ] && [ -n "${2:-}" ]; then
  ref=$2
  if [ -d "$kept/$(key "$ref")" ]; then
    cp -R "$kept/$(key "$ref")" target/dumps/base
    echo "base: the kept dumps of $(git rev-parse --short "$ref")"
  else
    tree=$(mktemp -d)
    trap 'git worktree remove --force "$tree" >/dev/null 2>&1 || true' EXIT
    git worktree add --detach --quiet "$tree" "$ref"
    if [ -f plans/local-plan.json ]; then
      mkdir -p "$tree/plans"
      cp plans/local-plan.json "$tree/plans/"
    fi
    # The commit's own script dumps it (and keeps it, a clean tree), as its own PlanDumpTest writes.
    "$tree/tools/dumps/compare.sh" base > /dev/null
    cp -R "$tree/target/dumps/base" target/dumps/base
    echo "base: dumped from $(git rev-parse --short "$ref")"
  fi
  ls target/dumps/base; exit 0
fi
if [ "$label" = base ] && [ -z "$(git status --porcelain)" ] && [ -d "$kept/$(key HEAD)" ]; then
  cp -R "$kept/$(key HEAD)" target/dumps/base
  echo "base: the kept dumps of $(git rev-parse --short HEAD)"
  ls target/dumps/base; exit 0
fi
if ! ./mvnw -q test -Pdump -Ddump.label="$label" > "target/dumps/$label.log" 2>&1; then
  tail -40 "target/dumps/$label.log"; exit 1
fi
keep "target/dumps/$label"
[ "$label" = base ] && { ls target/dumps/base; exit 0; }
exec python3 - target/dumps/base target/dumps/current <<'EOF'
import json, pathlib, sys
from collections import Counter
from decimal import Decimal

SETS = {'.engine.tables', '.errors'}

def canonical(x, path=''):
    if isinstance(x, dict):
        return {k: canonical(v, path + '.' + k) for k, v in x.items()}
    if isinstance(x, list):
        items = [canonical(v, path + '[]') for v in x]
        return sorted(items, key=lambda v: json.dumps(v, sort_keys=True, default=str)) if path in SETS else items
    return x

def load(path):
    with open(path) as f:
        return canonical(json.load(f, parse_float=Decimal))

def summarize(a, b):
    changes = Counter()
    def walk(x, y, path):
        if isinstance(x, dict) and isinstance(y, dict):
            for k in set(x) | set(y):
                if k not in y: changes['dropped ' + path + '.' + k] += 1
                elif k not in x: changes['added   ' + path + '.' + k] += 1
                else: walk(x[k], y[k], path + '.' + k)
        elif isinstance(x, list) and isinstance(y, list):
            if len(x) != len(y): changes['length  ' + path] += 1
            for u, v in zip(x, y): walk(u, v, path + '[]')
        elif x != y:
            changes['changed ' + path] += 1
    walk(a, b, '')
    for k, count in changes.most_common(12):
        print(f'          {count:5} {k}')

base, current = (pathlib.Path(p) for p in sys.argv[1:3])
status = 0
for f in sorted(base.glob('*.json')):
    if not (current / f.name).exists():
        status = 1
        print(f'MISSING   {f.name}')
        continue
    a, b = load(f), load(current / f.name)
    if a == b:
        print(f'same      {f.name}')
    else:
        status = 1
        print(f'DIFFERENT {f.name}')
        summarize(a, b)
sys.exit(status)
EOF
