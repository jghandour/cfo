# Testing

How the engine's numbers are kept right: the rules for tests and scenarios, what each kind of test catches, how a
calculator is brought to complete, and how the projection's use of the calculators is checked. AGENTS.md points here;
these rules bind as AGENTS.md's do.

The failure this guards against: a rule taken from a misreading of the law, with tests written by the same misreading.
Most defects so far were found by a second reading of the statute, not by a test, because a hand check shares its
author's reading. So every layer below aims at a check that doesn't share the engine's reasoning.

## Rules

### Scenarios

- A figure worked by hand is asserted where it is, not inside a recorded response: a full `response.json` fails on every
  field added or reshaped, and its re-record proves nothing. So a full `response.json` is kept only for what it alone
  checks: each endpoint's wire contract (`wire-contract*`, `explained-wire-contract`) and its 400-shape / JSON-reader
  refusals (`invalid-*`). A calculator's hand-worked cases are its worked examples (below); a projection's hand-worked
  figures are its sparse `expected.json` + `checked.md` checked on `PlanCase`'s shared run (`ExpectedFiguresChecks`); a
  no-model endpoint's guarantees live in its contract tests in `app`; and validator refusals live in each calculator's
  or area's Java validation tests.
- A calculator's worked examples: `<Calculator>WorkedExamplesTest` in its package (`CapitalPropertyWorkedExamplesTest`,
  `HstWorkedExamplesTest`), plain JUnit on the calculator itself, the request built in Java and normalized as the
  endpoint does. Each test is one whole case worked from the law before the engine ran: its Javadoc holds the working
  (the facts, each provision and the figure it gives), and it asserts the figures the working gives, on the response's
  typed lines, nothing more. A figure is taken from the working, never from what the engine answers. Its helpers are the
  calculator's `TestUtils` (docs/code.md, Tests).
- A hand-checked scenario is kept (ported) only for what no other test of the calculator checks, and nothing is checked
  again that doesn't need to be (the owner, 2026-12-17: with prejudice, and pragmatically). It is dropped where the
  calculator's tests already assert its rule, its arithmetic on its part and its wiring through the calculator's
  response, the commit naming the test that covers each one dropped; where in doubt and the rule is asserted somewhere,
  it goes. Kept: a case at the cent (a rounding, a split), one where two rules meet, one about an order (two deaths on a
  day), a defect's check, where no other test holds that. A working gone stale (its `checked.md` no longer gives its
  figures, or says they were re-recorded and not checked again) isn't worked again: the scenario is dropped where its
  rule is covered, else ported with the recorded figures, its Javadoc saying they are a regression's, not a hand
  check's. For a calculator with a reference model (personal tax, corporate tax, payroll, the CPP) the model's
  comparison counts as the other test (the owner, 2026-12-17): a scenario whose rule is in the model's scope is dropped,
  and what is ported is what the model can't see (a case outside its scope, a defect's check it missed).
- Each scenario is a directory under `src/test/resources/scenarios/<endpoint>/<name>/`: wire-contract and `invalid-*`
  scenarios hold `request.json` and `response.json`, posted by `ScenarioTest` to their endpoint (mapped in `ENDPOINTS`;
  `invalid-*` expects 400, the rest 200; `explained-*` posts with `explain=true`). Validator refusals are asserted in
  Java on requests built in code; `invalid-*` JSON scenarios stay only for JSON-reader refusals (missing `_type`,
  unknown constant, wrong JSON type) and one representative 400 error-response shape per endpoint. The projection
  scenarios live one level deeper, in topic folders: `projections/<topic>/<name>/`, the topic one of `household`
  (people, relationships, events, time), `accounts` (accounts, holdings, registered plans, transfers), `drawdown`
  (funding order, conversions, bracket filling), `benefits` (CPP, OAS, GIS, child benefits, credits), `tax` (the
  person's return: credits, losses, instalments, splitting), `corporations` (corporate years, dividends, payroll,
  freezes, TOSI, shareholder loans), `estates` (death, probate, shares at death), `property` (real estate, insurance),
  `budget` and `validation` (the projection endpoint's `invalid-*`); a new one goes in the folder of what it mainly
  pins.
- Keep scenarios small (a few years, round numbers) so expected values can be checked by hand. Verify expected values
  independently; never just copy the current output.
- A scenario made redundant (its cases covered by a specification or another scenario) is deleted without asking, named
  with the reason in the commit.
- One way for every calculator within its verification tier (live differential reference model vs. JaCoCo + PIT gates):
  its tests follow the same pattern and mechanics as every other calculator in that tier. A change to how one is tested
  is made to all of them, or the rest go on the roadmap; never a calculator handled its own way.
- Updating wire-contract snapshots: `./mvnw test -Dscenarios.update=true` rewrites differing `response.json` files in
  place (preserving key order, set order, ignored paths and tolerance via `ScenarioJson.updated`), for a commit that
  says why. `-Dscenarios.only=<path>` (`property-at-death`, `projections/estates`) runs only the scenarios under it.
- Wire contracts: every endpoint keeps one small snapshot named `wire-contract` (the request's defaults, the response as
  Jackson writes it, its warnings and `engine.tables`), plus one more for each distinct response shape or `_type`
  (`wire-contract-<what>`, and `explained-wire-contract` for the projection trace). It checks what `OpenApiSpecTest`
  can't: JSON serialization on the wire.
- Projection scenarios: a hand-checked plan holds `request.json`, a sparse `expected.json` (strict keyed paths via
  `ExpectedPath` to the hand-worked figures only) and its `checked.md` (trimmed to the derivation;
  `ExpectedFiguresChecks` holds every figure and date in `expected.json` to appear in `checked.md`). A plan that pins no
  hand-worked figure is an input-only plan fixture (`request.json` alone). Neither has a `response.json`, and
  `ScenarioTest` skips them; `ProjectionScenarioChecksTest` runs every check that reaches each plan (all accounting
  identities, trace checks, cross-checks, `ProjectionInvariantsChecks`, and `ExpectedFiguresChecks`) on one shared run
  (`PlanCase`), and `McpServerTest` holds the endpoint's live answer to the tool's output schema.
- The tests' clock is fixed (`FixedClockBeanConfig`, October 30, 2026 in Toronto, in every context the tests start), so
  nothing a request leaves to "now" moves with the calendar; no test reads the system clock.
- The calculators validate nothing (docs/architecture.md, Validation), so in the tests' contexts each calculator bean is
  wrapped (`ValidatingCalculatorsBeanConfig`, not in the application) to validate every request the projection builds
  for it: a scenario or `ProjectionScenarioChecksTest` fails on one it wouldn't take, or whose `FormLine` amounts are
  off their lines' precision. `CalculatorRequestsValidChecks` does the same for each request a plan maps for the
  calculators (`POST /api/v1/projections/calculator-requests`). The benchmark and dump tests validate too: the
  benchmark's warm-up runs, its counted and timed ones not (`ValidatingCalculatorsBeanConfig.unvalidated`), as
  validating is the guard's work, not the projection's.
- The specifications reach their calculator as the endpoint does: each `*Engine` takes its beans from the one context
  all of them share in a JVM (`SpecificationContextEngine`, started with `specification=true`, which leaves
  `ValidatingCalculatorsBeanConfig` out), sends the generated request through the calculator's `<Name>Normalizer`
  (completed and validated once), then calls the calculator itself. A case the normalizer refuses is a case the
  generator shouldn't draw, or a refusal the model expects and compares.
- Every scenario whose request takes a year names it (`year`, `pay.year`, `month`, `benefitYear`, `asOfYear`, a plan's
  `startDate`), never leaving it to the clock; HST, probate and OAS estimates take none. Scenarios are year-specific but
  not copied for each year: the reference models run every year a calculator offers; a published-example oracle belongs
  to its year, and a new year's example is added beside it; a hand-checked scenario stays on its year while that year is
  offered, and when it drops out is retired or moved forward with a fresh check; validation and shape scenarios name a
  year only so that it's fixed.
- `OpenApiSpecTest` checks the live OpenAPI spec (`/v3/api-docs`) and keeps `src/main/resources/api/commands.tsv` in
  sync (`-Dopenapi.update=true`).

### A change of cost

- What a run costs is checked as results are: `tools/check.sh` runs `tools/benchmark/counts.sh verify`, every benchmark
  case's calls and allocation (a search and stress cases among them) against the committed baseline
  (`src/test/resources/benchmark/counts.txt`), whenever a change reaches `planning`, `app` root, or the benchmark (or
  with `--full`). A commit that moves one past 5% brings the new baseline (`counts.sh baseline`) and says in its message
  what costs more or less and why; a regression is then a decision in the commit making it, not a slowdown found later.

### A change that moves results

- Never mix result changes with structure changes in one commit. A restructuring commit leaves the plan dumps identical
  (`tools/dumps/compare.sh`).
- Where the calculator has a reference model (below), the model is the check: a change it covers is checked by its
  comparison, extended first from the law where it doesn't reach the case yet, and by the independent review. A worked
  example (Scenarios, above) is still written where a reader should be able to follow one worked case of a new rule, or
  where the case rests on what the model doesn't compare (defaults, warnings, per-year detail, inputs it doesn't draw).
  A hand-checked scenario that moves only in figures the model checks takes a dated line in its `checked.md` naming the
  change and the model's comparison, in place of a full recheck.
- Where there's no model, a commit that changes results comes with a case worked from the law before the engine runs: a
  calculator's worked example (a retired model's calculator: Coverage and mutation gates), the projection's hand-checked
  scenario. A hand-checked scenario it moves, where every figure that moved follows from that change as its commit
  traces it (the payments it names, by what it explains), takes a dated line in its `checked.md` naming the change and
  the figures that moved, in place of a full recheck; the commit's review checks the moves against the cause. A figure
  the check works out that moves otherwise, or by more than the cause explains, is worked again from the request, a
  dated paragraph. The projection keeps its hand-checked scenarios: what they check is how the pieces combine, which no
  calculator's model covers. One that checks nothing of how they combine, its figures already checked by a calculator's
  published example or reference model, is a regression: its `checked.md` and its `response.json` go (Scenarios, an
  input-only plan fixture), the reason in the commit.

### Writing tests

- Judge a run by Maven's exit code: surefire's reports can be stale (a failed compile, a dump run leaves old ones).

- A calculator's rule is tested on the calculator, in its own package: a whole case in its worked examples, an edge or a
  part in its unit tests. A scenario is for the endpoint (a refusal, the wire contract) and for the projection.

- How the tests' Java is written (AssertJ, where a test lives, the properties' runner): docs/code.md, Tests.

### Verification tests

- `T1LinesVerificationTest` checks T1 lines 12100 to 13000 one at a time, against cases worked by hand
  (`src/test/resources/t1-lines-2026-on.json`), within $1.
- `IntegrationVerificationTest` checks corporate and personal tax together: a dividend paid from a corporation's income,
  taxed at the top bracket, against the published integrated rates (`integration-2026-on.json`, worked by hand there).
- `<Calculator>PublishedExamplesTest` (`CppPublishedExamplesTest`) runs every file in the calculator's
  `src/test/resources/published/<calculator>/` (A calculator, complete, 4), each to the digits the source publishes. A
  case a request can't take yet is `pending` in its file, with its reason, and fails once it passes; one of another
  year's figures is `otherYear`, skipped with its reason; a source that departs from the statute is `sourceRounds`,
  `sourceMethod` or `sourceDeparts`. An example of several people or years is a case each (`cases`). A quote is held to
  its source's stored text.
- `CitationsTest` holds every `@FormLine`'s and `@Statute`'s name to its source's words in
  `src/test/resources/citations.json` (each form's or act's URL, version and the day read), and requires each
  `@Statute`'s operative words beside it (what sets the rate, threshold or formula the code applies, quoted): a citation
  added or renamed needs its source read and recorded there, and the code compared with the words. It also requires
  every quote and every provision's words (a quote may elide with "...") to be in the law's stored text (below).
- `FormPrecision.offPrecision` (`common.testing`) lists a request's or response's `@FormLine` amounts not at their
  line's precision (docs/code.md, Money and dates); `ValidatingCalculatorsBeanConfig` asserts it's empty on every
  calculator request and response in the test contexts (scenarios, published examples and projections alike). A line in
  cents can't be off: `Money` is whole cents.
- The law's text is in the repo under `src/test/resources/law/` for each act and regulation `citations.json` cites
  (`law` names its file there): consolidated federal acts and regulations are stored whole and unmodified as
  `<law>-<version date>.xml` (from `justicecanada/laws-lois-xml`, version date `lims:current-date`), Ontario statutes
  and regulations are stored whole as `<law>-<version date>.txt` (from e-Laws, version date `dateFrom`, with the King's
  Printer for Ontario note), and annual or historical federal amending acts are stored as `<law>-<version date>.txt`
  (assent date, with the Reproduction of Federal Law Order note — whole for recent acts, and by cited sections for five
  1990–2000 amending acts). Each `.txt` file starts with its source, version, the day downloaded and its jurisdiction's
  reproduction note. Read the law there, not on the web (`node tools/citations/read.mjs <law> [section ...]` prints a
  stored file's sections as plain text, stripping XML markup for federal `.xml` files);
  `node tools/citations/download.mjs` adds a new act, refreshes versions, or fetches a section for an extract-only
  historical act. The federal files also keep a statute's "amendments not in force" and related provisions, where
  Justice Laws prints them.
- Each year (and when a budget or bill is said to change a cited provision) `node tools/citations/recheck.mjs` compares
  the current texts with the stored files and fails if a cited provision's words changed, listing each with the
  `@Statute` and reference file that cite it. Read each, change the code and citations.json where the law did (a
  result-moving change follows "A change that moves results"), then `node tools/citations/download.mjs` stores the new
  versions.
- `ProjectionInvariantsChecks` runs the accounting identities over every scenario's and benchmark/dumped plan's
  projection (and the local plan when present) on the run `ProjectionScenarioChecksTest`'s other checks share, a failure
  naming the plan, year, person and amounts (identities: its Javadoc). In short: balances move by their flows; room and
  pools carry from year to year; booked tax is the returns' tax less refunds, and what was withheld, paid in instalments
  and settled; transfers between the household and a corporation net to nil; slips are what was booked; and each
  person's return and each corporation's year is the standalone calculator's on what the response reports. The
  identities are checked on the nominal side, to the cent; the real side once, as the nominal deflated. The checks that
  read a plan's own projection (the explained trace, the real side, the corporate tax calculator's year) run in one
  `@TestFactory`: each plan is run once (`SharedRuns`), its projection explained and plain and its requests read from
  that run, every such check is made on it before the next plan's, and none is kept, so a pass over the plans is paid
  once, not once a check.

## Structural rules

Rules the build holds with no exception list: a rule test asserts none of what it forbids is there, and a citation
manifest refuses any `"pending"` entry. The fast non-Spring structural ones take the `rules` tag (`@Tag("rules")` or
`@ArchTag("rules")`, including `TestPackageRulesTest` and `SpecificationIsolationTest`; AGENTS.md, Commands), while
Spring endpoint contract checks (including `PlanAmountsTest`, `OpenApiSpecTest`, and `McpServerTest`) take `contract`.

- **Structured Scope**: what each calculator leaves out, one file a calculator in `src/main/resources/scope/<slug>.json`
  (its README there), rendered by `app.guide`. `ScopeRulesTest` holds each entry: one refused by validation names a real
  validator and has an `invalid-*` scenario or test, an unwired field is a real field of its request, a deferred one
  resolves to a live section of docs/roadmap.md, and its provisions and form lines are in the stored law and forms;
  `referenceNotesPointToLiveRoadmapSections` also checks that every `docs/roadmap.md` section pointer in
  `src/main/resources/reference/` JSON files resolves to a live section or entry.
- **The rule tests**: `TimeKeyRulesTest` (taxation, benefit, and calendar year types; docs/code.md),
  `ConventionRulesTest` (Java, Spring, record, validation, and switch rules; docs/code.md), `ArchitectureRulesTest`
  (package boundaries, bean registration, and no `@Statute` calculation in `planning`; docs/architecture.md),
  `ProvincialRulesTest` (no province-specific terms in shared code, messages, or guides; AGENTS.md), `CitationsTest`
  (Verification tests, above; also each `docs/<file>.md, <Section>` a comment cites), `GuideHtmlTest`
  (`everyInternalGuideLinkResolvesToARealSectionAndAnchor`), `ReferenceYearCompletenessTest` (every reference file has
  every published year; `src/test/resources/rules/future-amendments.json` lists enacted amendments not yet in force),
  and `SpecificationRulesTest` (reference-model, coverage-gate, and published-oracle rules). `RuleScopes` holds the
  canonical package, area, and vertical lists and request/response model classifiers shared across the rule tests,
  guarded by `ArchitectureRulesTest.everyMainPackageIsClassifiedInRuleScopes`.
- **Calculator wiring**: `CalculatorWiringRulesTest` reflects over every calculator request `planning` and the composite
  calculators build: each field is set, forwarded untouched, or listed in its scope file's `unwiredFields`; and
  `planning` builds each calculator's request in one `<Calculator>Requests` class, never inline across books and
  projectors.
- **Reverse citations**: `tools/citations/manifests/` lists every line of each form and every subsection of each
  provision the engine works from (its README there); `CitationsTest` requires each to be a `@FormLine` or `@Statute` in
  main code, named by a reference file's source, or an entry of a scope file.
- **Boundary regions**: Reference models, below (`common.specification.BoundaryRegions`).
- **Lifecycle events**: `LifecycleEventInvariantsTest` runs the projection's invariants over the four lifecycles most
  likely to break across years and owners: a death, a separation, a corporation's short or off-calendar fiscal year, and
  opening balances mid-life.
- **Spring only in `app`**: a calculator's or an orchestrator's test outside `com.jagsits.financial.app` is plain JUnit,
  never `@SpringBootTest` (`SpecificationRulesTest`). So tests come in three kinds: a calculator's own, fast and without
  Spring (with a reference model for the four that keep one: personal tax, corporate tax, payroll and the CPP; the rest
  under Coverage and mutation gates, below); an orchestrator's, on plain-Java stand-ins for the calculators, with no tax
  arithmetic and no Mockito; and the scenarios and invariants, on the suite's one Spring context.

## The layers

| Layer                | What it is                                                                                                 | What it catches                                                      | What it can't                            |
|----------------------|------------------------------------------------------------------------------------------------------------|----------------------------------------------------------------------|------------------------------------------|
| Reference models     | A second implementation of a calculator, from the law, compared over thousands of random cases             | A misreading, a missed case, a wrong reference value, wrong indexing | A reading both share (hence the reviews) |
| Published oracles    | `src/test/resources/published/`: ESDC's tables, CRA's and T4127/T4032 examples                             | The engine against figures someone else worked                       | Only the cases published                 |
| Worked examples      | A calculator's `WorkedExamplesTest`, a plan's `checked.md`: worked from the statute before the engine runs | A rule's reading at a case a reader can follow                       | Cases nobody wrote down                  |
| Regression scenarios | Responses kept to see what moves: an endpoint's wire contract, the endpoints with no model                 | Unintended moves                                                     | Whether the number is right              |
| Invariants           | `ProjectionInvariantsChecks`: identities every projection must keep                                        | Bookkeeping slips anywhere in a plan                                 | A consistent error                       |
| Cross-checks         | Each projected return and corporation-year rerun through its standalone calculator                         | The projection and the calculators disagreeing                       | A mapping both take from the same place  |
| Citations            | `CitationsTest`: each `@FormLine`/`@Statute` held to its source's words                                    | A citation that doesn't say what the code does                       | The code's arithmetic                    |
| Independent reviews  | A second agent reads the statute and the change, not the author's conclusion                               | Everything above misses, including shared readings                   | Nothing is run                           |

## Coverage and mutation gates (retired reference models)

Calculators whose differential reference model has been retired (listed in
`src/test/resources/specification/coverage-verified.txt`) are gated permanently on JaCoCo branch coverage (>= 95% on
their calculation and validation classes, enforced by `tools/check.sh` (`tools/coverage/verify.py`, scoped via
`--calculators` to the calculators reached by the diff, or all with `--full`) against
`src/test/resources/specification/coverage-gates.json`, running only their fast non-Spring unit and published-example
tests) and on PIT mutation testing (`-Pmutation`) at retirement and whenever their rules change.

Practical rules for running JaCoCo and PIT:

- Always run `test-compile` in the same Maven invocation before `pitest:mutationCoverage`
  (`./mvnw -q test-compile pitest:mutationCoverage -Pmutation ...`), so `maven-dependency-plugin:properties` resolves
  `${org.mockito:mockito-core:jar}` for PIT's minion JVM; clean up any `hs_err_pid*.log` left by timed-out minions
  before committing.
- `jacoco:report` is not bound to `test`; run `./mvnw -q test jacoco:report -Pcoverage ...` (as `tools/check.sh`'s
  coverage step does) so `target/site/jacoco/jacoco.xml` is regenerated.
- A fixture built once in a `static` field answers for every PIT mutant run in the same JVM, so a mutant in what builds
  or caches it survives: the test that pins setup or caching builds its own instance.
- A rule that only one stored jurisdiction's data reaches is tested on a stand-in reference file (such as
  `WithdrawalLimitsTestUtils.standIn`) rather than left uncovered.
- Name every test class of a coverage or PIT run: a pattern (`CapitalProperty*Test`) takes the model's tests and the
  plan's with it, and reports the model's coverage as the suite's.
- A list or an amount a request's JSON gives as null is skipped (`common.Json`): it stays the builder's default. A
  validator's guard on one is reached by a builder's explicit null, a `withX(null)`, or the constraint asked directly; a
  group that runs only once the rest is valid (`EstateIncomeTaxRequest.Claims`), the same.
- A surviving mutant is dead code as often as a missing test (a field only written, a fallback no valid request reaches,
  a sort a later sort repeats): remove it rather than test it.
- Before a model is deleted, look for who else computes through it: the T3's was the shares at death model's too.

## Reference models (specifications)

One per calculator, in a `specification` sub-package of the calculator's own (`personal.benefit.oas.specification`)
under `src/test/java`, with its resources in the same path under `src/test/resources`, its random cases and properties
run by the repository's own runner (`common.specification.property`, below). What two specifications share goes in
`common.specification`.

**Independence is the point.**

- Written from the statute, its regulations and the published rates and forms (CRA, ESDC, the province), its rules with
  their source cited.
- Never from the engine's code (only the request and response classes it maps to), and docs/model/ read only once the
  model is written, to settle differences.
- A published amount (a year's rates, thresholds and maximums) may be read from the stored reference data
  (`common.reference`, `src/main/resources/reference/`) rather than typed in again (the owner, 2026-12-17: a model's
  worth is checking the calculations, not the law's reference values). A model that reads them no longer shows a wrong
  reference file as a difference: a stored value is right by its check against the published source when it's stored.
- `SpecificationIsolationTest` (ArchUnit, no exceptions): nothing in a `..specification..` package uses the
  application's code outside `common` but each model's `*Engine` adapter, which maps a case to the calculator's request
  and the response back, and no specification uses another's but `common.specification`. `common`'s types are every
  model's to use (the owner, 2026-12-17: an exact `Ratio`, a form's `Precision`, the stored reference data, where a
  model would only write the same arithmetic or type the same table again); a rule of the law a `common` class holds is
  still written again in the model, from the law.

**Conventions, not law.** Where the engine makes a planner's choice the law doesn't (how future CPI is formed, what a
real amount is deflated by, how a break-even is counted), the model takes it as a given input, named in the model,
rather than reverse-engineering it. The engine states its conventions in the calculator's own file in docs/model/ and
docs/api.md; one that isn't stated is a gap to fix there first. Everything else is the law's.

**Readings.** A model records a reading only where the provision's words admit more than one meaning (the first instant
of a month, when an age is attained, what "to the extent" reaches) or the model takes what the law leaves open (CRA's
practice, a convention named above), in a line or two on the method the reading governs, with the section. It never
restates the law: the statutes' text is in `src/test/resources/law/`, and the section cited at the method is enough. The
class's Javadoc holds the sources (each Act and regulation, the date it was read) and the facts the law asks that the
request can't express.

**Years.** A model holds each year's published amounts as its own per-year table, and the comparison runs every year the
calculator offers (`GET …/years`). Years past the last published one are where indexing lives: the only convention is
that future CPI is the plan's inflation; the model applies each statute's own indexing rule from its text (ITA s. 117.1:
the ratio to the thousandth, the amount to the dollar; the Taxation Act, 2007 s. 23; CPP Act s. 18; OAS Regulations s.
8), and the comparison draws projected years, so `IndexedByYear` (or a calculator's own chain) is checked against the
law for every indexed amount. When a new year's tables are published, its amounts go into the reference files, and into
each model that still holds its own table.

**Provinces.** A calculator with a provincial part has a model built the same way: the federal part, and each province's
part chosen by province, with that province's published figures. A province added to the engine is added to the model
too.

**The comparison.**

- Random cases (a new random seed each run; a failing property's seed is reported, and `-Dspecification.seed=<seed>`
  with `-Dtest=<Class>#<property>`, or `@Property(seed = "…")`, draws the run again: a run's nth try is drawn from its
  seed's nth split, so a seed gives the same tries in the same order alone or with its class, whatever ran before it and
  however many tries are asked; `-Dspecification.try=<n>` with the seed runs its nth try alone, the earlier splits taken
  without drawing, so a long run's failure replays in seconds, the boundary regions' coverage not asserted),
  `-Dspecification.cases=` of them (the pom's `specification.cases`): 100 in the normal build (CI runs none: AGENTS.md,
  Commands). `-Plong-running` runs each calculator's comparison at 20,000 (every other property stays at its normal
  tries) and prints each property's seed: `tools/long-running.sh` runs every model, or the classes named, each held to
  its budget (docs/performance.md, The budgets), when a model or a fix lands (`tools/check.sh --long`).
- A run collects every difference, the same way at 100 cases and at 20,000: each comparison property
  (`@CollectsDifferences`, with `common.specification.Differences`) runs every try in full, records a differing one with
  its case and passes it, and fails once, at its end. A try's differences are what its comparison gives `Differences.of`
  (each `<field>: model …, engine …`), each part that asserts run through `Differences.check` whatever the parts before
  it found, and whatever the try throws (an `Assume` still skips the try, the differences found before it kept). The
  report groups the tries by cause: the first difference's field, its indices dropped (`differs at …`); a refusal by its
  whole line, indices dropped and numbers masked, so by the fields each side refused (`refusals differ: …`); the engine
  or the model failing (`the engine failed: …`, the exception and the deepest frame of ours it passed); or an assertion
  the property makes outside `Differences` (`asserts: …`, its message's first line, numbers masked: a draw's own checks,
  such as corporate tax's "the draw is valid"). The report's first line gives the tries, how many differed and the run's
  seed; then each group's count, largest first, and its three smallest cases (by their text's length) with their tries,
  up to twelve groups. `target/comparison/<Class>.<property>/` keeps the report (`report.txt`), every differing try's
  first difference (`findings.txt`) and each case shown (`group-<n>-try-<t>.txt`, the case's record text, as
  `RecordText` reads it back). One group replays alone:
  `-Dspecification.replay=<its files, comma-separated> -Dtest=<Class>#<property>` runs those cases, read back, in place
  of the draws, the run ending after the last (a case that doesn't read back, by the run's seed), each case's every
  difference shown whole. Collecting replaces shrinking: a comparison's report gives each group's smallest cases, and a
  group is shrunk, where it needs to be, by a test of its own (`SurveyCaseShrinkTest`, `RecordShrink`).
- The runner (`common.specification.property`: `@Property`, `@ForAll`, `@Provide`, `Arbitraries`, `Combinators`,
  `Assume`) is the repository's own, on JUnit 5: a property is one JUnit test whose tries the runner makes
  (`PropertyRunner`), an example a plain `@Test`. Every draw is made of whole-number choices (`Source`), so a failing
  case is shrunk by drawing again from fewer and smaller choices: the shrunk case is always one its arbitraries can
  draw, whatever they're combined from, within 2,000 tries and ten seconds. A number is drawn evenly from a range of up
  to a thousand values and by size from a wider one (as often a few dollars as a few hundred thousand), one time in
  twenty from the range's edge cases (its ends, nil, one either side); `Generators.between` and `longsBetween` draw
  evenly whatever the width, and a comparison's stages are drawn without edge cases (`withoutEdgeCases`), their regions
  weighed by the shared draws. Lists take each size from their least to their most as often. A try an `Assume` refuses
  is discarded, and a run that checks fewer than one try in `maxDiscardRatio` (five) fails.
- Ranges that cross every threshold; sweeps just below, at and above each threshold the model has.
- A kept model's comparison declares the statutory regions its draws must reach (`common.specification.BoundaryRegions`)
  and records each try's; that none went unhit is asserted from 1,000 cases (`assertAllHitWhenCasesAtLeast`), so the
  long run holds it and a normal run's 100 can't fail on a rare region missed by chance (the CPP's child-rearing was,
  about a run in twenty).
- Every figure both give, the model's written at its line's precision as the engine's is, compared for equality (A
  calculator, complete, 11): a gap is a difference, settled at its provision. No suite compares within an allowance.
- Every election drawn, never searched: the model chooses nothing. Where the law leaves a choice to the taxpayer, the
  generator draws it and both sides file what's drawn; the engine's choosing (its electing calculator) is tested for
  optimality on the engine alone (A calculator, complete, 10), never against a search in the model.
- A refused request is a response: compared by each refused field's path and code, the model working the refusals of
  what the law or the Scope refuses (not shape errors, which validation alone owns), the draws mostly valid. Where a
  calculator gathers its refusals (personal tax's: every field refused, across every return, in one response), both
  sides refuse the same set, defined once: R0, the refusals of the request as given, and R1, those of the request with
  every field R0 names read as not given (a claim nil, an election not made, a fact its absent default), worked once;
  the request refuses R0 ∪ R1, no third pass. A total held to a limit counts only the claims no other rule refuses (a
  refused claim is none claimed, as s. 118.93 reads "deductions claimed"), the years a carry-back reworks included: in
  R0 a loss year's pools are those its preceding years leave reworked with each claim they refuse as none (personal
  tax's line 40427 against the minimum tax they didn't deduct), or as given where that reworking refuses again; R1
  reworks its own request's preceding years as given, with no further reading, a claim it refuses itself (a T1A line
  past its own amount L) none in its pools as in R0's. A calculator that walks dated entries tests each against the
  entries accepted before it: a refused entry is none made for those after it.
- Property tests on both: monotonicity (more income never less tax, but at a cliff the law makes, named), symmetry
  (swapping spouses swaps results), no jump at a threshold the statute doesn't put one at.
- A survey mode (`-Dspecification.survey=N`) tallies differences by every field they reach, past the first a try's group
  is keyed by: hundreds of raw mismatches become a few hypotheses.
- A part of the draw an unsettled difference reaches is parked behind a switch (`-Dspecification.<name>`, its Javadoc
  saying why, with the seed and both figures, and its roadmap entry naming it), never by widening the comparison or
  skipping the case; with the switch off the draw is the same as before it. Once 2,000 cases pass at two seeds the
  switch is deleted and its draw made always (for example, the couple model's two deaths in a year).

**Differences.** Each is settled by reading the law at its source; the model is wrong as often as the engine.

- The model wrong: fix the model.
- The engine wrong: fixed in the engine from the law, in a commit of its own after the model's; never recorded, and the
  model never follows the engine (A calculator, complete, 11).
- The law unclear: settled from the provision's words, by an independent reading where it's close (AGENTS.md, Working
  with the owner); never the owner's question.

A model's reading can still match the engine's wrong one; the independent review of each fix looks for that, and where
it finds one the model is extended from the law before the engine is touched.

## A calculator, complete

A calculator is complete when:

1. Its verification gate is in place: either a live differential reference model, by year and (where it has one) by
   province, with its indexing checked (kept for the four core calculators: personal tax, corporate tax, payroll, and
   CPP), or permanent JaCoCo branch coverage (>= 95%) and PIT mutation gates (`coverage-verified.txt`,
   `coverage-gates.json`) after retiring its differential model (`SpecificationRulesTest` enforces one of the two for
   every calculator).
2. Every difference the reference model (or coverage/mutation pass) found is fixed, each fix reviewed against the
   statute.
3. Its roadmap section holds no more than upkeep and watches: what it lacks against the rest of this list, and every
   defect found in it, is an entry there until done (docs/roadmap.md is the only list of it).
4. Its published oracles run: every worked example an official source gives for it that the request can take, each a
   verification case citing its source, page and year. The Acts give formulas, not computations; the examples are in
   what's published around them: CRA's guides and folios (T4127, T4012, T4037, T4040, ...), Finance's explanatory notes
   for each change, ESDC's pages (CPP, OAS, the recovery tax, sharing), Ontario's guides and budget papers. Collected in
   the calculator's turn, by whoever writes its model (they read the same sources). An example the engine disagrees with
   is a defect, or an example from another year, said so beside it; a third party's figures (TaxTips.ca) are no oracle
   and no test reads them. Required, and first: a calculator's turn starts with them, since they prove the rest, and it
   isn't complete without them (except the six calculators for which CRA and Ontario publish no worked numerical
   examples, `SpecificationRulesTest.NO_PUBLISHED_EXAMPLES`: capital property, corporate attribution, land transfer tax,
   corporate tax reconciliation, corporate compliance, and GIFI statements). And immutable: a published example's inputs
   and expected figures are the government's, never brought up to the engine. No update switch touches them (they live
   apart from scenarios, under src/test/resources/published/, with their own test); each case carries the source's own
   words or table row it was typed from, and its test checks the expected figures appear in them. A case changes only to
   correct a typing error against its source, quoted in the commit; a disagreement is fixed in the engine, or the case
   is marked as another year's figures. Where the source departs from the law, the case keeps the source's figure, the
   law's is asserted beside it, and the file says how and quotes the provision, by kind: `sourceRounds`, where the
   source rounds and the law doesn't (CRA's partial reduction cut to the cent): the test fails if the two differ by more
   than $0.05 (`PublishedExamples.SOURCE_ROUNDING_LIMIT`), so a real disagreement can't be filed as rounding, or, where
   the source works to the cent a line the form writes in whole dollars, `"precision": "DOLLARS"` with the gap bounded
   at five dollars (`PublishedExamples.roundingLimit`: the source rounds, not the model); `sourceMethod`, where it works
   by a method the law doesn't prescribe (T4127's federal formulas, where the Income Tax Regulations s. 102 sets the
   withholding), the gap not bounded; `sourceDeparts`, where it departs from the Act's words beyond rounding (T7B-CORP's
   short year paying two instalments where s. 157(1.1)(a) adds a third), the law's asserted exactly. A day the source
   names as the law does (T7B-CORP's instalment due dates) is asserted against the response's day of that name
   (`dueDate`), as published, never against the day the Interpretation Act s. 26 runs it to past a holiday
   (`paymentDate`, asserted beside it where the source says a payment then is on time). Named "published examples", in
   `src/test/resources/published/<calculator>/` (the calculator as its endpoint names it: `cpp-estimate`, `payroll`),
   one file per source example named `<publisher>-<document>-<year>-<example>.json`, lower case: the publisher `cra`,
   `esdc`, `finance`, `ontario`, or a regulator (`osfi`, `fsra`); the document as the publisher names it (`t4127`,
   `t4155`, `s1-f3-c2`, `budget-2018`); the tax or benefit year its figures belong to; the source's own label for the
   example (`example-3`) or its section when unnumbered (`cra-t4127-2026-example-1.json`,
   `esdc-cpp-retirement-2026-early-start.json`). A published table is one file (`esdc-cpp-maximums-2026.json`). Each
   holds `source` (publisher, document, edition, section or page, URL, the day read), `quote` (the source's words or
   table row), `request` and `expected`. One test a calculator, `<Calculator>PublishedExamplesTest`
   (`CppPublishedExamplesTest`), runs every file in its folder.
5. Its scenarios are pruned: a regression scenario whose every figure the model or unit/worked-example suite checks goes
   (the owner's standing approval, named in the commit). Kept: published-example oracles, `invalid-*` validation, the
   wire contract (Rules, Scenarios: what the model doesn't compare, the defaults, each shape of response, the warnings,
   the parsing, an input it doesn't draw), and hand checks that pin a reading.
6. Its request and response follow the government's forms (docs/api.md, Shaped by the government's forms): each field a
   form line, slip box or statement figure, or a question the law asks, no input of our own, and every line a form it
   files gives written in its response; a calculator finished before the rule is reworked to it. Each form it cites is
   stored as text with its guide, as the law is (`src/test/resources/forms/<form>-<edition yyyy-mm>.txt`, `yyyy` where
   the edition gives no month, named by its `form` and `guide` in citations.json: the form's text from its PDF, an XFA
   form's from its template), and `CitationsTest` holds every line's quote to the stored form.
7. Its scope is stated and enforced: its items are in docs/model/README.md's Scope alone (its docs/model/ file and its
   guide section carry one "Not covered" pointer line to it), and wherever its request can express something out of
   scope, validation refuses it with a message naming the limit, the field's Javadoc saying why; nothing out of scope
   accepted and ignored (in each calculator's turn, not as a sweep).
8. Its formulas work their figures as the law does (docs/code.md, Money; docs/model/conventions.md, A form's precision);
   its requests and responses `Money` alone, and its published examples and model pass with `Money` in whole cents.
9. It's pure (docs/architecture.md): a complete request in, its forms out, choosing nothing. Every loop, search and
   choice in it read against its statute and classed: a dependency the law or the facts make (rounds, `FixedPoint`), an
   election the law leaves to the taxpayer, a trustee or a legal representative (a request field named after its form
   line), a written figure worked back, or a report worked from it.
10. Where it has elections, its optimizing calculator (docs/architecture.md, `corporate`) is tested for optimality on
    the engine alone (every value on small ranges, none near the answer doing better), never against a second search.
11. Where it keeps a reference model, it's exact against its model: both sides draw every election and write each line
    at its form's precision, so the comparison has no tolerance and parks nothing: no differences file, no `Departure`
    the model follows the engine on, no workaround in the model, the engine or a test for a defect found; a departure
    from the law is fixed in the engine, never recorded; the only exceptions, each named in its test with its reason: a
    rounding order the law leaves open (docs/model/conventions.md, both sides), and a generator drawing cents, not finer
    inputs. Every (unconfirmed) entry in its roadmap section read at the primary source and settled.
12. The projection reads its figures (docs/architecture.md, Principles): no law it applies is worked out in `planning`
    instead; what the projection needs of it is a request field the projection fills and a figure the response gives.
13. For the four calculators that keep a reference model, one specification comparison, fast: its generator draws every
    kind of request the calculator takes, the focused regions (a death, child-rearing, shared custody, a threshold's
    edge) weighted branches of it, and the property compares the whole response, the engine's against the model's; only
    it runs at the long run's 20,000 cases (the build's tries, which `-Plong-running` sets), so a calculator's
    20,000-case time is that of 20,000 requests: one comparison at 20,000. Every other property (a metamorphic one, the
    model or the engine against itself, a published or hand-worked example) declares its own tries, the shared normal
    count, in the long run too. That time within its budget (docs/performance.md, The budgets): `tools/long-running.sh`
    fails a class past it.

A complete calculator changes for a change in the law or a defect, updating its reference model (where kept) or
re-running its coverage and PIT mutation gates (where retired).

## The projection's use of the calculators

How the projection's wiring to every calculator is checked and enforced:

- **Structural wiring (`CalculatorWiringRulesTest`, `@Tag("rules")`)**: reflects over every downstream calculator
  request constructed by `planning` and by composite calculators (`estate`, `corporate.tax`, `personal.tax`,
  `personal.benefit.oas`, `payroll`) to require that every field is wired or declared in
  `src/main/resources/scope/*.json` `unwiredFields`, and that `planning` builds each calculator's request in one
  `<Calculator>Requests` mapper class.
- **Per-plan request and invariant checks (`ProjectionScenarioChecksTest`)**: sharded across eight classes
  (`ProjectionScenarioChecksTest` and `Shard1`–`Shard7`) so test JVMs run plans in parallel;
  `-Dprojections.only=<path>[,<path>]` (a topic, a scenario, a benchmark file) runs only the matching plans on shard 0.
  On one shared projection run per plan (`PlanCase`), it runs `CalculatorRequestsValidChecks` (every `FromPlan` request
  mapped for `POST /api/v1/projections/calculator-requests` and calculator prefill requests populated from a plan pass
  their calculator's normalizer and validator), `CalculatorRequestsChecks`, sixteen per-calculator `*RequestsChecks`
  classes (each checking the mapped fields against what the plan and year say; `TosiRequestsChecks`,
  `SpousalAttributionRequestsChecks`, `ProbateRequestsChecks`, and `CapitalPropertyRequestsChecks` read the projection's
  live recorded calls from `PlanCase.recorded` via recording beans in the test context), plus `NormalizedTwiceChecks`,
  `ExpectedFiguresChecks`, `ProjectionOutcomeChecks`, `CorporatePoolsChecks`, `CdaRoomChecks`, `GiftsByWillChecks`, and
  `ProjectionInvariantsChecks`. A check's own cases, on plans or runs no scenario makes, are a `*Test` beside it that
  calls it (`TosiRequestsTest`); a test of one mapper alone is in its package
  (`planning.household.projector.ChildBenefitRequestsTest`).
- **Cross-checks (`ProjectionInvariantsChecks`)**: reruns every projected personal return and corporation-year through
  the standalone calculators to verify the projection and calculators agree; the `*RequestsChecks` and
  `CalculatorWiringRulesTest` above close the gap by verifying the mapping itself.

## Reviews

Every change to a rule gets an independent reading before it merges (AGENTS.md, Parallel agents). A hand check written
from the engine's output instead of the law is reported as a restatement, and redone.
