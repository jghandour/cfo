# Canadian Family Office

A Canadian household and its corporations: calculators for their tax and benefits, a planning engine, and (next) their
books. Ontario's rules so far. Spring Boot 4 (Jackson 3), Java 25 (`.sdkmanrc`), Lombok, Maven wrapper, Error Prone with
NullAway. The plan is one stateless endpoint, `POST /api/v1/projections` (full request in, full projection out, nothing
stored), with the searches over it (`/api/v1/optimizations`); beside it a standalone calculator for each tax and benefit
(docs/model/README.md, How each calculator is verified, lists them), each with its own endpoint and MCP tool, and a page
where the owner asked for one.

The goal is to get things done properly and efficiently. The code should be obviously correct.

## Docs

- [README.md](README.md): what it is, how to run it, and where it stands. Update it when a feature lands.
- [docs/roadmap.md](docs/roadmap.md): work still to do, by calculator and part of the plan, what's next in order. Build
  in small, reviewable increments; don't add fields or modules ahead of the current step. Remove an entry (or its
  finished part) in the commit that completes it; add new ideas as they come up, in their calculator's section, with no
  dates. An entry lists only what's left, never what was done: each slice's commit updates it, not the last one alone,
  and repoints a design it links when the slice moves what the design cites.
- `docs/designs/`: designs for work not started (an area, a feature, a backlog of ideas), each linked from its roadmap
  entry. When the work is built, what it describes moves into the docs above and the design is deleted.
- [docs/performance.md](docs/performance.md): how the engine's and the checks' speed is measured, where they stand, and
  what was tried and not kept (with its numbers), so it isn't tried again without a new reason. Add to it when a
  performance attempt fails.
- [docs/model/](docs/model/README.md): how the engine models Canadian tax and benefits: simplifications, what isn't
  modelled, choices that aren't obvious and their sources; the Scope list, `conventions.md` (what every calculator and
  the projection share), one file per calculator and one per part of the plan. Update it when a modelling choice
  changes; each calculator's turn updates its own file. It describes what the engine does now, never what's left to do
  (the roadmap's alone): a gap is stated as what the engine does in its place, with a pointer to its roadmap section.
- [docs/architecture.md](docs/architecture.md): the principles, the packages and their main types, and the design
  choices that need their reasons kept.
- [docs/code.md](docs/code.md): how the code is written: Spring and beans, value classes, nullability, methods and
  comments, requests and their validation, reference data, money and dates.
- [docs/ui.md](docs/ui.md): the pages' rules and how the pages are built.
- [docs/testing.md](docs/testing.md): how the numbers are kept right: the rules for tests and scenarios, the reference
  models, when a calculator is complete, and how the projection's use of them is checked.
- [docs/api.md](docs/api.md): how requests and responses are shaped and named. New fields follow it.
- `src/main/resources/guide/<area>/<section>.md`: the guide (what each input means and where it comes from), one file a
  section, rendered by `app.guide` for the help page and the MCP server (docs/ui.md, Help). Keep it current as inputs
  change.
- `src/main/resources/reference/README.md`: the reference data files.
- `plans/` (git-ignored): the personal plan (`local-plan.json`) and `local-plan.md`, what it still needs, if present.

What the engine does in detail is in the code and the scenarios, not here. Nothing is kept in an agent's own memory: a
rule, a ruling of the owner's or a lesson learned goes into these docs, where every session reads it.

## Scope: Canada and the United States

Only what affects Canada and the United States is in scope, and corporations are the household's own Canadian-controlled
private corporations, operating or holding (the owner). What's out and what's deferred, each with what the engine does
when a request reaches it, is recorded in the structured Scope files (`src/main/resources/scope/<slug>.json`, enforced
by `ScopeRulesTest` and rendered into the guide) and summarized in docs/model/README.md's Scope: nothing on it is built,
proposed or put on the roadmap as work (a deferred item's entry excepted). The calculator's file in docs/model/ and its
guide section point to Scope rather than listing exclusions again, and validation refuses it where a request can express
it.

## Parity between corporations and individuals

Where the same thing exists for a corporation and a person (investments and their distributions, gains realized on
purpose, interest on cash, loss carry-forwards, opening balances from the last return, tax payment timing), both should
support it, through the same code where the bookkeeping is the same (`planning.investment`) and with each owner's own
tax rules. When adding a feature to one side, add it to the other or put the gap on the roadmap.

## The government's forms

Every request and response, the calculators' and the projection's, follows the forms of the government that administers
the thing (CRA, ESDC, the province): its lines, boxes and figures, named and annotated after them, not properties of our
own; what the law asks that no form shows is a field named as the law has it. The form gives the shape, the law the
figures. The rules: docs/api.md, Shaped by the government's forms.

## Provinces

The engine is built for every province; Ontario's are the only rules in so far. Build for that properly, not for
Ontario:

- A province's rules, tables, forms, statutes, programme names, dates and defaults are its own: its `Ontario*`
  strategies and records, its reference files, its constants. Shared code names none of them, so a province is added by
  adding its own, never by editing shared code; `ProvincialRulesTest` checks it.
- Fix a leak structurally, even with no second province yet: no "Ontario until another province comes", no exception
  lists in the rule tests, no convention stretched to cover it. When the full fix looks heavy, look for the lighter
  structural one (the statute named where each jurisdiction's rules are: `@StatuteByJurisdiction`) before settling for
  less. What can only be done once a second province exists goes on docs/roadmap.md, not into an exception.
- The pages get the province from the API (the provinces offered, the result's), never write one in (docs/ui.md).

## Layout (`com.jagsits.financial`)

Areas by what they're for, each a set of verticals that own their request model, calculation, validation constraints and
bean config: `common`; the calculators (`payroll`, `capital`, `hst`, `realty`, `personal`, `corporate`), which depend
only on `common` and each other, never on the plan; `estate`; `accounting` (what happened); `planning` (what might); and
`app`, the only one that uses `planning`. The full rules, `planning`'s two sides and its shared packages, and the design
rules that cut across packages: docs/architecture.md, Package rules. `ArchitectureRulesTest` checks them.

## The law

Follow the law as written, never an assumed future fix. Where the engine may disagree with the law, read the statute and
CRA's guidance from the primary source (the statutes and regulations cited are stored as text in
`src/test/resources/law/`, docs/testing.md; read them there), fix it and say what changed: whether to follow the law is
never a question. A rule's text that gives an odd result in projected years is implemented as written, the oddity noted
in the calculator's file in docs/model/ (an assumption only as an explicit option). The law wins over speed: a rule's
cost is reported in its commit, never avoided by skipping small amounts. A departure found but not yet fixed goes on
docs/roadmap.md under its calculator or area, marked (unconfirmed) until the statute is read; its fix corrects
docs/model/ wherever that described the old behaviour as the law.

## Working with the owner

- Settle everything you can alone before asking: from the law, the docs' rules and the obvious recommendation; act, and
  say what was chosen. A reading of the law is never the owner's question (The law): it's settled from the provision's
  words, by an independent reading where it's close. A fact the law asks for that a request can't express is a field of
  its own (The government's forms), not a question. Only a choice the law leaves open (presentation, the API, precision,
  a planner's convention) goes to the owner, asked with the question picker: concrete options, the recommended one
  first.
- Hold open questions as long as they can be and ask them together. Once a recommendation is built, record the decision
  in the relevant file in docs/model/ (what was chosen, why, and the alternatives). When the owner names a batch, stop
  and report once it's done, rather than starting the next.
- Finish what was started: a calculator isn't called done, and its work isn't paused for a report, while any of its
  roadmap entries, moves or departures are left; no "done but for these" split. What the work uncovers (a departure, a
  gap) is folded into it, never left out to keep an estimate. Merge and push in small increments along the way.
- What's found is fixed, not parked on the roadmap: a review's MUSTs, SHOULDs and NITs alike, and a defect or gap met
  along the way. The roadmap takes only what the work can't settle: an owner's question, a departure not yet confirmed
  (The law), a failure main has too. A docs-only pass is the exception: a defect it finds is documented as what the
  engine does now and put on the roadmap, its fix offered in a line, with no engine change, dumps or counts.
- Near a push only MUST fixes go in; what a later review finds is fixed straight after the push, in the same session,
  not parked on the roadmap. A branch is reviewed before it merges, not after, so a fix isn't the next one's base.
- Push after every batch, and only once `tools/check.sh` has passed locally: a push never relies on CI to find what the
  local check would. A batch is frozen once its check starts: nothing more is added to an unpushed branch; new work goes
  to the next batch, pushed as soon as its own check is green.
- The owner's review of a calculator judges its design and readability, not its law: it never vouches for a figure. A
  defect found later was missed by the verification (docs/testing.md), and why is looked into.
- Housekeeping costs what it's worth: mechanical moves and drops, not hand checks by frontier-model agents. State the
  cost of an expensive part and ask before spending it.
- Keep a live checklist (`update_steps`) up to date whenever working through a multi-step plan (including work handed
  off to other agents that you will review or clean up), and start status updates with a local timestamp.

## Before you start

Read the file for the work first; its rules bind as these do:

- Java, main code or tests: docs/code.md (`ConventionRulesTest` checks what it can of it).
- A new package, type or dependency between them: docs/architecture.md (Package rules; Types that look alike, one type
  per concept).
- A test, a scenario, or anything that moves a result or what a run costs: docs/testing.md.
- A request or response field: docs/api.md.
- A page: docs/ui.md (The rules).

## Parallel agents

- Build small work inline; use at most four editing subagents at once, on disjoint packages or files (read-only agents
  aren't counted).
- Subagents may compile (`./mvnw -q test-compile`), never run tests, start the app, or leave background processes. The
  coordinator runs tests one Maven invocation at a time, and after each agent finishes checks
  `ps -Ao pid,ppid,etime,command` and stops any stray processes by PID (never by pattern, never the owner's app on
  8080).
- Pick models explicitly and state which model each subagent uses in updates to the owner: frontier for law readings,
  design, and reviews; mid-tier for mechanical work or settled designs; lightweight for lookups.
- Rule or shape changes get an independent read-only review before merging (findings marked MUST or SHOULD, with
  file:line and a concrete fix; nothing MUST left at merge).

## Editing

- Work in a git worktree of your own (`.worktrees/<name>`, or your harness's built-in worktree isolation), branched from
  `origin/main`, unless the owner says to stay on main; the main checkout is the owner's. `plans/` is git-ignored, so
  link it from the main checkout (`ln -s <main checkout>/plans plans`) for the local plan's dumps and counts. After the
  checks, push with `tools/push.sh` from the worktree, two commands never chained: `tools/push.sh scan` (the scan
  below), then `tools/push.sh` on its own (`-m <message>` optional for the squashed commit's message). It squashes the
  branch's commits into one, rebases onto `origin/main`, fast-forwards the main checkout when it is on `main` and pushes
  `main` (or the branch to `main` when the main checkout is on another branch or has conflicting local edits), then
  removes the worktree and its branch, stopping at the first step that fails. Git isn't run by hand for any of these
  steps, nor chained with anything else. The one exception: while another session is working in the main checkout, push
  only your own commit (`git push origin <branch>:main`, a fast-forward), leaving the main checkout and the other
  worktrees alone.
- Commit only your own changes, `git commit -- <your paths>` after `git status --short`: never `git add -A`, `git add`
  of a directory, `git commit -a`, or `git add` then a plain `git commit`. A new file is added by its own path
  (`git add <file>`) and committed with the rest by path. The owner stages and edits files too (anything you didn't
  touch is theirs, `A`/`M` in the first column included): a stray `A ` belongs to another change.
- Personal details (names, birth dates, balances, salaries, statements) only in the git-ignored `plans/`; committed
  examples, scenarios, comments and docs use fictional people (Alex, Sam). A result of the local plan (net worth, a
  year's tax, a balance) is as personal: committed files and commit messages give it as a share or a timing, never an
  amount. Before a push, scan what the branch adds for them as a step of its own and read it all (`tools/push.sh scan`
  prints it and records it as scanned; the push refuses a branch changed since); never chain the scan and the push.
- Code is read, searched and edited with the file tools; shell commands, scripts and `sed` are for what those can't do
  (the Commands below, git), data files (scenario JSON, reference data) and analysis. A rename or move is made by hand,
  the compiler and the tests its check.
- When the `spannercg` MCP server is available, use it for cross-file symbol lookup, callers/callees, and impact checks
  across Java and frontend code before brute-force grepping (`tools/spannercg/README.md`). The index tracks whichever
  checkout was last indexed (usually `main`), so verify lines in a divergent worktree with file tools; use file tools
  for `docs/`, scenario JSON, and `src/test/resources/law/`.
- The build formats the code (Spotless, palantir-java-format, 120 columns, applied at `process-sources`), the scenarios'
  JSON (Spotless) and the Markdown (tools/markdown/MarkdownFormat.java: paragraphs filled to 120 columns, tables lined
  up), so none of them is formatted by hand; CI checks them (`spotless:check`, `-Dmarkdown.mode=check`).
- A file you modify leaves with no warnings from the build (javac, Error Prone, NullAway: `./mvnw -q test-compile`), in
  the same commit. Fix the code; where a warning is wrong (a validator's null check on input not yet validated, a cast
  javac requires), suppress that one warning on the narrowest element, with the reason in a comment (a validator's
  `ConstantValue` on such a null check takes none: docs/code.md, Model).
- Every push goes through `tools/check.sh` and `tools/push.sh` (no bypass): `tools/check.sh` always runs the fast floor
  (Spotless and Markdown formatting, Error Prone/NullAway compile and relevant structural rules when applicable) and
  scopes heavy steps to what the diff reaches (including incremental checks on follow-up commits), so docs-only,
  comment-only, and formatting commits run only their fast verification before pushing.

## Commands

Each script's header says what it does and how it's called; what follows is when to use it.

- `tools/check.sh` before every push (faster by less work, never more at once: docs/performance.md, Rule): diff-aware
  via `tools/check-scope.py`, comparing against upstream (or the last passed check commit for follow-up commits when the
  same flags apply). Always formats first (`process-sources`), then runs Error Prone/NullAway compile and relevant
  `@Tag("rules")` tests where needed, and scopes `OpenApiSpecTest`, the JUnit suite (`-Dscenarios.only` /
  `-Dprojections.only` where applicable), JaCoCo coverage gates (`--calculators`), and `counts.sh verify` to what
  changed (falling back conservatively to full if `jdeps` is unavailable). `--full` forces every step; `--dry-run`
  prints the detected plan without running Maven; `--refactor` adds the plan dumps against the upstream branch; `--long`
  every model's 20,000-case run (skipping those specifications' 100-case pass); `--long-affected` only reached models'
  20,000-case runs; `--pages` the frontend lint, Vitest suite, and production build (auto-enabled when `frontend/` or
  `tools/pages/` change); `--cli` runs `CfoScriptTest` (auto-enabled when CLI/commands change). After a failure the fix
  is checked by `tools/check.sh --rerun` alone, never the whole check again for one fix. CI
  (`.github/workflows/build.yml`) runs a short check (`rules | contract`) that never stands in for it; a new pure
  structural test takes the `rules` tag (`@Tag("rules")` or `@ArchTag("rules")`), and a Spring endpoint contract test
  takes `@Tag("contract")`.
- `tools/push.sh scan`, then `tools/push.sh`, from the branch's worktree after `tools/check.sh` (Editing). The push runs
  outside the sandbox (the network, the repository's `.git`); the scan doesn't.
- `tools/squash-all-history.sh check`, then `run`, from the main checkout: main's whole history collapsed into one
  commit, here and on origin, the old history not kept. Only when the owner asks for it.
- `./mvnw test`: the whole suite in 3 test JVMs (`-DforkCount=1` for a single class).
- `node tools/pages/lint.mjs`, `node --test tools/pages/lint.test.mjs`, `npm --prefix frontend test`, and
  `npm --prefix frontend run build` (no app needed) for a frontend change; `tools/build-ui.sh` rebuilds `frontend/dist`
  and `tools/run.sh` rebuilds the UI and starts the app locally (`-Pfast`).
- `tools/dumps/compare.sh base [commit]`, the change, `tools/dumps/compare.sh check`: the whole projections compared,
  for any change meant to keep results identical. Not a test of correctness: scenarios are. No `./mvnw clean` while a
  baseline is pending: it deletes `target/dumps/base`.
- `tools/benchmark/counts.sh base`, the change, `tools/benchmark/counts.sh check`: calls and allocation, the gate for
  each change of performance work. Keep `src/test/resources/benchmark/large-family.json` covering new features; never
  re-baseline `counts.txt` to silence a regression — investigate first and verify warm medians back to back with
  `tools/benchmark/time.sh` (docs/performance.md). A change that moves the committed baseline on purpose runs
  `counts.sh baseline` and commits it, the cost and its reason in the message.
- `tools/benchmark/time.sh [cases]`: the warm medians against `BASE_REF`, once at the end of a batch, on a quiet
  machine.
- `tools/long-running.sh [classes]`: the reference models' 20,000-case runs, each class held to its budget;
  `--record <classes>` when a model's cases change on purpose; `--list [base]` the specifications a change reaches.
- `node tools/citations/download.mjs [dir [law ...]]` stores the cited law's text; `node tools/citations/read.mjs <law>
  [section ...]` prints a stored law's sections as plain text; `node tools/citations/recheck.mjs` is the yearly re-check
  (docs/testing.md, Verification tests).
- `python3 tools/comments/same-code.py [--formatting-only] [base [head]]` proves a change touched only comments (or
  formatting across Java, Markdown, JSON, and Spotless text files); `python3 tools/comments/wrap.py <files>` wraps
  comment lines past 120 columns.
- The app: start your own from your worktree on a free port
  (`./mvnw spring-boot:run -Dspring-boot.run.arguments=--server.port=<port>`, in the background), one instance a
  worktree (`curl -s localhost:<port>` first), and stop it by its PID when done; never stop a process by pattern
  (`pkill -f`). localhost:8080 is the owner's own app: never started, restarted or stopped.
- Spring Boot DevTools is on the classpath: recompiling (`./mvnw compile`) restarts the running app. Built frontend
  assets (`frontend/dist/`, rebuilt via `tools/build-ui.sh`, or hot-reloaded with `npm --prefix frontend run dev`) and
  the plans (`plans/`) are read from disk, so an edit shows on reload without restarting Spring Boot.
- A projection by hand, with the app running:
  `curl -X POST localhost:<port>/api/v1/projections -H 'Content-Type: application/json' -d @src/test/resources/scenarios/projections/household/couple-survivor/request.json`
