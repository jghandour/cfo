#!/bin/bash
# Collapses main's whole history into one commit with the same files, here and on origin. The old history isn't kept:
# nothing brings it back once this has run. Run from the main checkout, on main, outside the sandbox (the network,
# .git):
#   tools/squash-all-history.sh check                 fetches, then lists whatever stands in the way and the lines that
#                                                 name a commit of the history, changing nothing
#   tools/squash-all-history.sh run [-m <message>]    the check; the new commit (main's files less
#                                                 .git-blame-ignore-revs, whose commits go with the history); the
#                                                 forced push of it to origin's main, refused if origin moved; the
#                                                 main checkout moved onto it; then the old objects, cached dumps,
#                                                 rerere cache, and lost-found collected from .git. It stops at the
#                                                 first step that fails: nothing is collected before origin has the
#                                                 new commit.
# What stands in the way, since each would keep the old history alive or be lost with it: another worktree, an
# uncommitted change, main apart from origin's, any ref but main here (a branch, a tag, a stash, another remote's) or on
# origin (a branch, a tag, a pull request): each is merged or deleted first. The tracked files' lines that name a commit
# of the history (a scenario's checked.md, a test's comment) are listed by the check and left as they are: from then on
# they name nothing.
# GitHub keeps the old commits reachable by their ids for a while after the push: this tidies the history, it doesn't
# purge what a commit once held.
set -euo pipefail

die() { echo "squash-all-history: $*" >&2; exit 1; }
say() { echo "squash-all-history: $*"; }

blame_ignore=.git-blame-ignore-revs
# The tracked files but the one the squash drops.
tracked=(. ":(exclude)$blame_ignore")

mode=${1:-}
[ $# -eq 0 ] || shift
message=''
case "$mode" in
  check) [ $# -eq 0 ] || die "check takes no arguments" ;;
  run)
    if [ $# -gt 0 ]; then
      [ "$1" = -m ] && [ $# -eq 2 ] && [ -n "$2" ] || die "run takes -m <message> alone"
      message=$2
    fi
    ;;
  *) die "usage: tools/squash-all-history.sh check | run [-m <message>]" ;;
esac

root=$(git rev-parse --show-toplevel)
main_checkout=$(git worktree list --porcelain | sed -n '1s/^worktree //p')
[ "$root" = "$main_checkout" ] || die "run it from the main checkout ($main_checkout)"
cd "$root"

# The tracked files' words that name a commit of the history, one a line.
cited_commits() {
  { git grep -IohwE '[0-9a-f]{8,40}' -- "${tracked[@]}" || true; } \
    | sort -u \
    | sed 's/.*/& &/' \
    | git cat-file --batch-check='%(objecttype) %(rest)' \
    | sed -n 's/^commit //p'
}

# Everything in the way, each on its own lines; empty when nothing is.
problems() {
  local found
  [ "$(git branch --show-current)" = main ] || echo "the main checkout isn't on main"
  found=$(git worktree list | sed 1d)
  [ -z "$found" ] || printf 'other worktrees:\n%s\n' "$found"
  found=$(git status --porcelain --untracked-files=no)
  [ -z "$found" ] || printf 'uncommitted changes:\n%s\n' "$found"
  [ "$(git rev-parse main)" = "$(git rev-parse origin/main)" ] || echo "main isn't origin's main: push or pull first"
  found=$(git for-each-ref --format='%(refname)' \
    | grep -vxE 'refs/heads/main|refs/remotes/origin/(main|HEAD)' || true)
  [ -z "$found" ] || printf 'refs here other than main:\n%s\n' "$found"
  found=$(git ls-remote origin | cut -f2 | grep -vxE 'HEAD|refs/heads/main' || true)
  [ -z "$found" ] || printf 'refs on origin other than main:\n%s\n' "$found"
}

# The tracked files' lines that name a commit of the history.
cited_lines() {
  cited_commits | while IFS= read -r commit; do git grep -nIwF "$commit" -- "${tracked[@]}"; done | sort -u
}

say "fetching origin"
git fetch --prune origin
in_the_way=$(problems)
[ -z "$in_the_way" ] || die "in the way:
$in_the_way"
old=$(git rev-parse main)
count=$(git rev-list --count main)
cited=$(cited_lines)
if [ "$mode" = check ]; then
  [ -z "$cited" ] || printf '%s\n' "$cited"
fi
[ -z "$cited" ] || say "$(printf '%s\n' "$cited" | wc -l | tr -d ' ') lines of tracked files name a commit of the" \
  "history: after the squash they name nothing"
if [ "$mode" = check ]; then
  say "nothing in the way: run would collapse main's $count commits into one"
  exit
fi

tree=$(git ls-tree "$old" | awk -F'\t' -v drop="$blame_ignore" '$2 != drop' | git mktree)
new=$(git commit-tree "$tree" -m "${message:-The history to $(date +%Y-%m-%d) as one commit

The $count commits before it are gone (tools/squash-all-history.sh).}")
git diff --quiet "$old" "$new" -- "${tracked[@]}" || die "the new commit's files aren't main's: nothing changed"

say "pushing $new to origin's main, in place of $old"
git push --force-with-lease="main:$old" origin "$new:refs/heads/main"

git update-ref -m 'tools/squash-all-history.sh' refs/heads/main "$new" "$old"
git reset --quiet --hard
[ "$(git config --local --get blame.ignoreRevsFile || true)" != "$blame_ignore" ] \
  || git config --local --unset blame.ignoreRevsFile

before=$(du -sh .git | cut -f1)
say "collecting the old history from .git"
rm -rf .git/dumps .git/rr-cache .git/lost-found .git/ORIG_HEAD
git reflog expire --expire=now --all
git gc --quiet --prune=now
say "done: main is $new, one commit; .git went from $before to $(du -sh .git | cut -f1)"
