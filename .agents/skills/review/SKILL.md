---
name: review
description: >-
  Run a periodic codebase audit (backend and frontend, or a named area) for tax-law
  correctness, verification blind spots, and design, recording findings in docs/roadmap.md
  without making code fixes. Use only when explicitly asked for a periodic review (e.g.
  /review or /review <area>).
---

Review the codebase (or a named area, e.g. `/review personal`, `/review planning`, `/review frontend`) for tax-law
correctness, verification blind spots, and design, against AGENTS.md, docs/code.md, docs/architecture.md, docs/api.md,
docs/testing.md and docs/ui.md.

## Before reading

When no area is named, audit every area of the codebase (ordered by those read longest ago in `git log --grep="review"
-i`). Before launching a wide frontier-model sweep, state the planned areas, subagent fan-out and model tiers and ask
the owner (AGENTS.md, Working with the owner); track the pass with `update_steps`.

A finding is something nobody has decided or recorded yet. Read first, and give each subagent:

- docs/model/README.md's Scope and the area's structured Scope file (`src/main/resources/scope/<slug>.json`): what's out
  or deferred is never a finding.
- docs/roadmap.md: an entry already there isn't reported again (a finding that changes one edits it).
- `src/test/resources/rules/future-amendments.json`: enacted amendments not yet in force aren't reported as missing law.
- The area's files in docs/model/: a simplification or decision stated there is the owner's choice, not a departure,
  unless it is presented as the law rather than an intentional simplification or Scope decision, or contradicts a rule
  the engine claims to implement.
- docs/performance.md: what was tried and not kept isn't proposed again without a new reason.

## What to read

Tax: each rule the engine applies, read against the statute's or CRA's primary text, never against the code's comments,
docs/model/ or a secondary source. Read stored law in `src/test/resources/law/` through
`node tools/citations/read.mjs <law> [section ...]` (never raw XML) and forms and guides in `src/test/resources/forms/`
(`citations.json` names them). Read-only subagents run without network access: flag any unstored provision for the
coordinator to verify online at its primary source. Report each departure with the provision and its operative words.

Reference data: the rates, thresholds and indexed amounts in `src/main/resources/reference/`, each year's against the
published source its file names, an indexed amount against the Act's chain from its base.

The government's forms: beyond what `CitationsTest`, `ConventionRulesTest`, `ResultSourcesTest`, and the reverse
manifests (`tools/citations/manifests/`) enforce (see docs/api.md and docs/testing.md), look for semantic mismatches: a
property of our own where a form has one, `@Planner` hiding a statute concept on a response, or a field mapped to the
wrong line (docs/api.md, Shaped by the government's forms).

Provinces: a province's rule, table, form, statute, programme name, date or default in shared code, beyond what
`ProvincialRulesTest` catches (AGENTS.md, Provinces).

Design: the big shortcomings, not one-off methods, beyond what `ConventionRulesTest`, `ArchitectureRulesTest`,
`TimeKeyRulesTest` and `CalculatorWiringRulesTest` enforce. Choices to revisit for clarity, maintainability,
extensibility or performance. The projection working out a figure a calculator works out (docs/architecture.md,
Principles). Parity between household and corporation, in features and in design. Normalization where guards and special
cases are scattered through the code. Everything through flows. Strategy pattern or polymorphism where an `if` or
`switch` on a choice or a kind stands in.

Verification: beyond what the structural rule tests and coverage/mutation gates enforce (docs/testing.md, Structural
rules). For the four kept reference models (`cpp`, `payroll`, `personal-tax`, `corporate-tax`), look for shared-reading
blind spots where model and engine agree on a wrong reading; for the coverage + PIT calculators and `planning`, look for
gaps in `ProjectionInvariantsChecks`, prefix-snapshot and differential equivalence (`PreparedPlans`,
`DefaultYearRunner`), worked examples, or cross-year and cross-calculator seams (non-December-31 corporate year-ends
crossing `cutYear` or closing before an associate, live-to-death handoffs such as `RealPropertyCalculator` →
`PropertyAtDeathCalculator`, and same-day repeated events such as RRSP/RRIF withdrawals or an ordinary sale plus in-kind
gift).

Frontend: `frontend/` against docs/ui.md, beyond what `OpenApiSpecTest.frontendSchemaMatchesTheOpenApiSpec` and
`tools/pages/lint.mjs` enforce (docs/ui.md, The rules): look for subtle UI math or comparisons that belong in the API,
async race conditions (`AbortController`, sequence tokens, `planVersion` guards, Vue `flush: 'sync'` around hydration
flags), persisted-state hydration inheriting sample defaults, duplicated logic across views, progressive disclosure
tiers, entity selector and inspector drawer consistency, raw enum rendering instead of `enumLabel`, and field-level
`frontend/src/api/schema.d.ts` drift.

Doc drift: docs/model/, docs/architecture.md, docs/ui.md and the guide (`src/main/resources/guide/`) saying something
other than what the code does. The code is read first, the doc against it.

## How

Fan the reading out by area (`docs/architecture.md`'s areas: `common`, `payroll`, `capital`, `hst`, `realty`,
`personal`, `corporate`, `estate`, `accounting`, `planning`, `app`, plus `reference/` and `frontend/`) to parallel
subagents, each given its model explicitly and named to the owner (AGENTS.md, Parallel agents): frontier for the tax,
reference data, forms, verification and design readings; mid-tier for the provinces, frontend and doc drift readings.
Each brief is read-only (no edits, commits, Maven, app or background work), given the code and the sources, never a
conclusion to confirm; findings with `file:line`, the provision and its operative words where there is one, what's wrong
and a concrete fix, each `MUST` (a law error, a bug, a rule broken) or `SHOULD`; what was read and found clean said
plainly, along with any files or ranges not read (coverage boundaries) so the next review knows where to look.

Verify every finding yourself with the primary model, a law finding by reading the provision at its source (fetching
unstored provisions online where needed); drop what doesn't hold, is a one-off or is low-value.

## Deliverable

Each verified finding is a concrete, actionable entry in docs/roadmap.md, in the section of the calculator, part of the
plan or frontend it belongs to (opened if absent), naming the files and the fix, a law finding with its provision and
operative words; no dates. Never write open-ended "evaluate ..." bullets: if a change has a benchmark, budget, or design
trade-off, state the options and put it under `Waiting on the owner` instead. Where a finding represents a repeatable
class of bug, tag the proposed ArchUnit, contract, invariant, or lint rule inline so the fix session can implement the
rule first and sweep the codebase. Order or mark `MUST` findings ahead of design `SHOULD`s. A verified finding carries
no mark: only one whose source couldn't be read is marked `(unconfirmed)`, with what to store. Questions for the owner
go under `Waiting on the owner` at the top (opened for them if absent) with options and a recommendation.

Fix nothing in this pass: the audit ends at the roadmap, and the fixes are a session the owner starts (the one exception
to fixing what's found as it's found). If every area read is clean, report that in chat with no empty commit. Otherwise,
in a git worktree, commit docs/roadmap.md alone (its message listing the areas read and those found clean, so the next
review starts with what was read longest ago), run `tools/check.sh`, then `tools/push.sh scan` and `tools/push.sh`.
Close the chat summary with any new structural enforcements (ArchUnit, contract, invariant, or frontend lint rules) that
would prevent the classes of findings uncovered in this pass.
