#!/bin/bash
# Pushes the branch of the worktree it's run from to main, the steps AGENTS.md (Editing) names, in order, stopping at the
# first that fails. Run from the branch's own worktree (.worktrees/<name>), after tools/check.sh:
#   tools/push.sh scan              prints what the branch adds (git diff from where it left origin/main) for the scan
#                                   for personal details, and records it as scanned: read it all before pushing
#   tools/push.sh [-m <message>]    refuses unless the branch is committed and what it adds is what was scanned; then
#                                   fetches, squashes the branch's commits into one (-m gives its message; left out, a
#                                   single non-generated commit keeps its own, and several take the first's subject with
#                                   each commit listed in the body, skipping tools/check.sh's snapshot commits), rebases
#                                   onto origin/main unless it already contains it (stopping on a conflict; one in the
#                                   generated snapshots alone takes the branch's and stops for tools/check.sh),
#                                   fast-forwards the main checkout when it's on main (git merge --ff-only), pushes main
#                                   (or the branch to main when the main checkout is on another branch or has edits the
#                                   fast-forward would touch), and removes the worktree and its branch
# The scan and the push are two commands, never chained. The push needs the network and writes the repository's .git, so
# it runs outside the sandbox; the scan doesn't.
set -euo pipefail

die() { echo "push: $*" >&2; exit 1; }

worktree=$(git rev-parse --show-toplevel)
main_checkout=$(git worktree list --porcelain | sed -n '1s/^worktree //p')
branch=$(git branch --show-current)
record="$worktree/target/push-scanned"
checked="$worktree/target/check-passed"

[ "$worktree" != "$main_checkout" ] || die "run it from the branch's own worktree, not the main checkout"
[ -n "$branch" ] && [ "$branch" != main ] || die "not on a branch of its own (on '${branch:-a detached HEAD}')"

# What the branch adds, from where it left origin/main: the same before and after a rebase that needs no hand-resolving.
added() { git diff "$(git merge-base origin/main HEAD)" HEAD; }
# The generated table the build updates (tools/check.sh re-records it).
generated_files='src/main/resources/api/commands\.tsv'
generated_subject='Formatted, and the generated snapshots re-recorded (tools/check.sh)'

# Builds the squashed commit message when -m isn't given: a single non-generated commit keeps its full message,
# several take the first's subject with each listed in the body (skipping tools/check.sh's snapshot commits).
build_squash_message() {
  local base=$1
  local all real count first sha
  all=$(git log --reverse --no-merges --format=%H "$base..HEAD")
  real=''
  while IFS= read -r sha; do
    [ -n "$sha" ] || continue
    if [ "$(git log -1 --format=%s "$sha")" != "$generated_subject" ]; then
      real="${real}${sha}"$'\n'
    fi
  done <<< "$all"
  real=${real%$'\n'}
  [ -n "$real" ] || real=$all
  if [ -z "$real" ]; then
    git log -1 --format=%B HEAD
    return
  fi
  count=$(printf '%s\n' "$real" | wc -l | tr -d ' ')
  first=$(printf '%s\n' "$real" | head -n 1)
  if [ "$count" -eq 1 ]; then
    git log -1 --format=%B "$first"
  else
    git log -1 --format=%s "$first"
    echo
    while IFS= read -r sha; do
      [ -n "$sha" ] || continue
      printf -- '- %s\n' "$(git log -1 --format=%s "$sha")"
    done <<< "$real"
  fi
}

message=''
has_message=false
case "${1:-}" in
  scan)
    [ "$#" -eq 1 ] || die "usage: $0 [scan | -m <message>]"
    [ "$(git rev-list --count origin/main..HEAD)" -gt 0 ] || die "nothing to push: $branch has no commits past origin/main"
    git log --oneline origin/main..HEAD
    echo
    git diff --stat "$(git merge-base origin/main HEAD)" HEAD
    echo
    added
    mkdir -p "$worktree/target"
    added | shasum -a 256 > "$record"
    echo
    echo "push: recorded as scanned; read the diff above for personal details, then run tools/push.sh on its own"
    exit 0
    ;;
  -m)
    [ "$#" -eq 2 ] && [ -n "${2:-}" ] || die "usage: $0 [scan | -m <message>]"
    message=$2
    has_message=true
    ;;
  "") ;;
  *) echo "usage: $0 [scan | -m <message>]" >&2; exit 2 ;;
esac

[ -z "$(git status --porcelain --untracked-files=no)" ] || die "uncommitted changes in $worktree: commit or drop them first"
untracked=$(git status --porcelain --untracked-files=normal | grep '^??' || true)
[ -z "$untracked" ] || die "untracked files in $worktree (they'd be lost with it):
$untracked"
[ -f "$record" ] || die "not scanned: run tools/push.sh scan and read it first"
[ "$(added | shasum -a 256)" = "$(cat "$record")" ] || die "the branch changed since it was scanned: scan it again"
[ -f "$checked" ] || die "not checked: run tools/check.sh on the committed branch before pushing"
if [ "$(added | shasum -a 256)" != "$(sed -n 1p "$checked")" ]; then
  checked_commit=$(sed -n 2p "$checked")
  if [ -n "$checked_commit" ] && git cat-file -e "$checked_commit^{commit}" 2>/dev/null; then
    die "the branch changed since tools/check.sh passed at $(git rev-parse --short "$checked_commit"): run tools/check.sh (it checks only what changed since then)"
  fi
  die "the branch changed since tools/check.sh passed: run tools/check.sh again"
fi

echo "push: fetching origin"
git fetch origin
base=$(git merge-base origin/main HEAD)
! git diff --quiet "$base" HEAD || die "nothing to push: origin/main already has $branch"
commit_count=$(git rev-list --count "$base..HEAD")
merge_count=$(git rev-list --merges --count "$base..HEAD")
if [ "$commit_count" -gt 1 ] || [ "$merge_count" -gt 0 ] || $has_message; then
  if ! $has_message; then
    message=$(build_squash_message "$base")
  fi
  if [ "$commit_count" -gt 1 ] || [ "$merge_count" -gt 0 ]; then
    echo "push: squashing $commit_count commits into one"
  else
    echo "push: updating commit message"
  fi
  git reset --soft "$base"
  git commit -q -F - <<< "$message"
fi
if git merge-base --is-ancestor origin/main HEAD; then
  # Already on origin/main: it fast-forwards as it is, with nothing to replay.
  echo "push: $branch already contains origin/main, no rebase"
else
  echo "push: rebasing $branch onto origin/main"
  regenerated=false
  if ! git rebase origin/main; then
    # A conflict in the generated snapshots alone is no one's to resolve by hand: the branch's copy is taken, and
    # tools/check.sh re-records them from the rebased code (and commits them) before the branch is pushed.
    while [ -d "$(git rev-parse --git-path rebase-merge)" ] || [ -d "$(git rev-parse --git-path rebase-apply)" ]; do
      conflicted=$(git diff --name-only --diff-filter=U)
      [ -n "$conflicted" ] && [ -z "$(echo "$conflicted" | grep -vxE "$generated_files" || true)" ] \
        || die "the rebase stopped (git rebase --abort to undo it); resolve it, then run tools/check.sh and scan again"
      echo "push: the rebase's conflicts are in the generated snapshots alone; the branch's taken:"
      echo "$conflicted" | sed 's/^/  /'
      # shellcheck disable=SC2086
      git checkout --theirs -- $conflicted
      # shellcheck disable=SC2086
      git add -- $conflicted
      regenerated=true
      GIT_EDITOR=true git rebase --continue || true
    done
  fi
  $regenerated && die "rebased, the generated snapshots' conflicts taken from the branch: run tools/check.sh (it re-records and commits them), then scan and push again"
fi
[ "$(git rev-list --count origin/main..HEAD)" -gt 0 ] || die "nothing to push: origin/main already has $branch"
[ "$(added | shasum -a 256)" = "$(cat "$record")" ] || die "the rebase changed what the branch adds: run tools/check.sh and scan again"
git log --oneline origin/main..HEAD

main_branch=$(git -C "$main_checkout" branch --show-current)
if [ "$main_branch" = main ] && git -C "$main_checkout" merge --ff-only "$branch"; then
  echo "push: main checkout fast-forwarded; pushing main"
  git -C "$main_checkout" push origin main
else
  if [ "$main_branch" = main ]; then
    echo "push: the main checkout has edits the fast-forward would touch; pushing $branch to main, the checkout left as it is"
  else
    echo "push: the main checkout is on '${main_branch:-a detached HEAD}'; pushing $branch to main, the checkout left as it is"
  fi
  git push origin "$branch:main"
fi

echo "push: removing the worktree $worktree and the branch $branch"
cd "$main_checkout"
[ ! -L "$worktree/plans" ] || rm "$worktree/plans"
git worktree remove "$worktree"
git branch -d "$branch"
echo "push: done"
