# Performance

How the engine's speed and the checks' are measured, where they stand, and what was tried and not kept, so an idea isn't
tried again without a new reason. The counts gate (`tools/benchmark/counts.sh verify`, run by `tools/check.sh`) guards
against regressions, and a change that moves them on purpose says its cost in its commit.

**Rule.** The checks and the tests are made faster by removing work (a repeated run, a Maven start, a test heavier than
it needs), never by running more at once. The coordinator's check is the only suite running (subagents never run tests:
AGENTS.md, Parallel agents), at the fork count measured fastest (3; six were slower: Tried, not kept); the check's steps
stay one after another.

## Measuring the engine

Three loops, over `BenchmarkCase`'s cases (`-Dbenchmark.plans=` keeps to the ones a change touches):

- **Counts, for every change** (`counts.sh base`, the change, `counts.sh check`): each case's calls by bean, exact, and
  the bytes it allocates (`getTotalThreadAllocatedBytes`, every thread; the least of a few runs after warm-ups).
  - Allocation is counted with escape analysis off (`-XX:-DoEscapeAnalysis`): on, JIT scalar replacement moved medians
    1-2% between identical runs; off, identical runs agree to 0.1%, so 0.2% is the noise line.
  - A search's runs go one at a time so parallel scheduling doesn't shift which run prepares a plan.
- **Counts against the committed baseline, on every check** (`counts.sh verify`): a 5% gate on each case's allocation
  and on each bean's calls across four committed cases:
  - `large-family`: 60-year household covering corporations, trust with rollout, inter-corporate/spousal/shareholder
    loans, loss harvesting and gain realization, target-weight rebalancing, CDA/NERDTOH pool-declared dividends, wasting
    freeze, post-mortem pipeline, charitable gifts by will, LIF/LIRA, FHSA, RESP/CESG, attribution, rental property,
    sole proprietorship, portfolio LOC, universal life insurance, and pension split fallback.
  - `corporate-couple-june`: corporate couple with OpCo on a June 30 fiscal year end closing after its regular year end
    in the same calendar year.
  - `search`: multi-goal (`MOST_TO_ESTATE`, `EARLIEST_RETIREMENT`) optimization over `large-family`.
  - `stress`: `large-family` under `CRASH_AT_RETIREMENT` and `CAPITAL_GAINS_TWO_THIRDS`.
  - Keep `src/test/resources/benchmark/large-family.json` covering new features and rules as they land.
- **Timing, at the end of a batch** (`tools/benchmark/time.sh`, `ROUNDS=4` near the noise): catches lock contention and
  cache effects; runs without counting proxies and with parallel search as in the app.

Measurement rules:

- Compare times only back to back (`time.sh`), same cases in the same order, on a quiet machine.
- When a plan's results change, compare bean calls too (doubled counts mean an extra pass, not slower code).
- A profile's share overstates what removing the work saves; a site under 2% of samples is rarely worth changing for
  speed alone.
- Never re-baseline `counts.txt` (or raise a budget) to silence a regression: investigate first and confirm warm medians
  back to back with `tools/benchmark/time.sh` against `origin/main` before accepting a new baseline.

Profiling with JFR:

- Benchmark case:
  `-Dtest=ProjectionBenchmarkTest "-DargLine=-XX:FlightRecorderOptions=stackdepth=256 -XX:StartFlightRecording=filename=...,settings=profile,jdk.ExecutionSample#period=1ms"`
  (keep samples under `ValidatingCalculatorsBeanConfig.unvalidated` to exclude validated warm-ups).
- Specification suite: same `-DargLine` with `-DforkCount=1` and `stackdepth=512`.
- Running app: `jcmd <pid> JFR.start name=p settings=profile filename=...`, run requests, `jcmd <pid> JFR.stop name=p`.

## Where the engine stands

Measured with full JIT and Parallel GC (`ProjectionBenchmarkTest`, budgets in `BenchmarkCase`), 2026-12-30. Allocation
baselines live in `src/test/resources/benchmark/counts.txt`.

|                          Case                          |        Warm median        | Budget |
|--------------------------------------------------------|--------------------------:|-------:|
| `large-family` (60 yr, all features)                   | 1.13 s (`OUTCOME` 1.04 s) | 4 s    |
| `corporate-couple-june` (OpCo June 30 year end)        | 150 ms (`OUTCOME` 132 ms) | 4 s    |
| `local` (git-ignored personal plan)                    | 358 ms (`OUTCOME` 327 ms) | —      |
| `search` (multi-goal optimization over `large-family`) | 1.75 s                    | 20 s   |
| `stress` (base + 2 presets over `large-family`)        | 1.75 s                    | 20 s   |

Key architectural invariants behind current speed:

- **Exact `long` arithmetic (`LongMath`)**: `Money`, `WorkingMoney` (scale 10 on `long` with `BigDecimal` overflow
  fallback), `Rate`/`Factor` (cached scale-16 `long` fast paths), and `Ratio` (`long` with `BigInteger` fallback) keep
  `BigDecimal`/`BigInteger` allocation to ~3–5% of a projection.
- **Shared preparation, caches, and prefix snapshots**: `PreparedPlans` shares normalized plans, market-independent
  `PlanBase`, inflation-keyed `PreparedPlan` (including across `DrawdownSplit` choices via `Decisions`),
  `HouseholdTax.ReturnsCache`, `CorporateCaches`, and settled pre-divergence `YearRunner.PrefixSnapshot` across stress,
  historical, and optimization runs.
- **Per-projection caches and fast paths**: `HouseholdTax.ReturnsCache` is shared across `PaymentRounds` and
  `TrustRounds`; `YearRunner.capitalPropertyCache` caches capital property answers per projection; `TradeRecord`
  maintains incremental per-property indexes, suspended-loss checkpoints, and s. 112(3) `DividendsReplay.Checkpoints`;
  `T2Return` caches returns strictly for wind-up groups (`anyWindUp`); `T1Return.taxTotal` and `OntarioTax.taxTotal`
  skip report-only schedules during inner pension-split search trials; and `TrustRounds` runs a single recap-carrying
  payment discovery pass on the initial empty trust state before settling on real trust payouts.
- **Convex and bounded solvers**: `PensionSplitting.LEAST_TAX` uses `common.solver.Convex` on proved convex pieces and
  `Optimum.lowest` on fallback pieces; `SharesAtDeath` uses `Optimum.lowestLevelled` / `lowestLevelledAnchored` and
  on-demand `NeverBelow` proofs for loss carry-backs.

## The checks

`tools/check.sh` is diff-aware via `tools/check-scope.py` (usage and flags: AGENTS.md, Commands, and the script header),
so heavy steps — `OpenApiSpecTest`, the JUnit suite (`forkCount=3`, 2 in CI, `-Xmx3g`, `-XX:SoftRefLRUPolicyMSPerMB=5`),
JaCoCo coverage gates, and `counts.sh verify` — run only for what the diff reaches.

What keeps the checks fast:

- **Shared projection runs (`SharedRuns`) & 8-way sharding**: `ProjectionScenarioChecksTest` and its 7 shards run each
  scenario once and run invariants, output-schema checks, and will-gift checks on that shared run.
- **Shared ArchUnit imports & lean Spring contexts**: `ImportedClasses` softly holds one import of main classes and one
  of test classes; `pom.xml` disables `springdoc-openapi` and MCP in Surefire by default; `spring.properties` caps
  `spring.test.context.cache.maxSize=4` per fork; `ValidatingCalculatorsBeanConfig` uses `weakKeys()`.
- **Parallel JaCoCo coverage gate**: runs retired-model calculator coverage tests across 3 forks with `jacoco:merge`.
- **Cached specification context & model memos**: specification tests share one Spring context per JVM
  (`SpecificationContextEngine`) and memoize repeated model work (`LastCases`, `LastPays`, `RightsOrThingsModel`).

## The budgets

Each remaining specification class's 20,000-case time (`-Plong-running`, on the pom's forks, quiet machine) has a budget
in `src/test/resources/specification/budgets.txt`: 1.25× measured time, minimum 10 s. `tools/long-running.sh` fails any
class past its budget; re-record (`tools/long-running.sh --record <models>`) only when a model's cases change on
purpose.

## Tried, not kept

Ideas that moved results or failed to beat the baseline, kept so they aren't re-tried without a new reason:

- **More test forks or concurrent Maven runs**: 6 forks (`0.5C`) ran slower than 3 (193 s vs 185 s; user CPU 1,506 s vs
  1,084 s) due to efficiency cores, memory bandwidth, and 6 Spring contexts. Concurrent Maven runs drove load to 110.
- **G1 or ZGC instead of Parallel GC**: interleaved on searches, Parallel GC ran 5–8% faster than G1 and no slower on
  single runs; ZGC was slower still.
- **Counts on GitHub's runner**: shared-runner allocation noise cannot hold a 5% gate and costs 4 minutes of quota.
- **Sharing the capital property cache across projections (in the bean)**: concurrent stress runs evicted each other's
  entries (15.4 s with 1,000 entries vs 8.1 s kept per projection).
- **Caching non-wind-up `T2Return` across calculator calls**: hit across repeated benchmark runs, distorting
  single-projection timings. Scoped strictly to wind-up groups (`anyWindUp`).
- **Parallel multi-start `CoordinateSearch`**: slower on 12 cores (`MOST_TO_ESTATE` 4-var: 53.2 s vs 50.3 s; 8-var: 50.0
  s vs 43.2 s) because each sweep's candidate batch already saturated the cores and concurrent starts added GC and cache
  contention.
- **Streaming speculative futures in `SpendingSearch`**: slower than barrier-waiting on `ahead(depth)` (0-var: 28.6 s vs
  21.4 s; 1-var: 106.5 s vs 100.2 s) because dead speculative virtual threads could not be interrupted and contended
  with the next step.
- **Coarser spending search ($5,000 instead of $1,000)**: 27% faster, but lost valid answers under $5,000.
- **Stopping a projection run at its first shortfall**: failed runs fail at median 93% of the way (~3% saved), and a
  later round can cure an earlier shortfall.
- **Growing accounts lazily only when read**: at most 3–4% savings, risking rounding and date-ordering drift.
- **Caching RRSP calculator calls**: withdrawal amounts are exact to the cent, so < 0.2% of calls repeat per plan.
- **Corporate model request without JSON round trip (`CorporateTaxComparisonTest`)**: form-line precision rounding in
  JSON serialization is part of the request contract; bypassing it changed requests.
- **T3 `leastTaxClaim` levelled on province credit alone**: exhausted the 2,000-eval limit when Ontario tax held flat
  under dividend/foreign credits; needs both federal and provincial figures in the level.
- **Secant step on capped declared dividends / raising OBCA s. 38(3) caps**: shifted shortfalls by 1¢ and increased
  stress reruns (89 → 95).
- **Tighter loss-carry-back slope ($0.80/$1) in `LossCarriedBackChosen`**: saved ~20% on will-gift plans, but is unsafe
  for provinces whose top rate + surtax exceeds the assumed bound; would require reading statutory slopes per
  jurisdiction.
- **Lock-free `ConcurrentHashMap` mirror in `RequestCache`**: doubled `CorporateTaxRequest.hashCode()` on misses and did
  not improve `search` wall-clock time.
- **Project Valhalla JEP 401 trial on JDK 28 EA (`28-ea+29-2360`, `--enable-preview`)**:
  - **Phase 1 (no code changes, JDK value classes only)**: moving from `25-oracle` to `28-ea+29` *without*
    `--enable-preview` cut default-JIT allocation 13–15% (`large-family` 2.33 → 1.99 GB, `search` 11.82 → 10.25 GB,
    `stress` 6.99 → 5.97 GB), while enabling `--enable-preview` added 2–5% allocation (`large-family` 2.09 GB, `search`
    10.45 GB, `stress` 6.11 GB) and ~3–5% wall-clock time (`large-family` 1,308/1,326 ms vs 1,232/1,220 ms on JDK 25;
    `search` 2,441/2,444 ms vs 2,410/2,351 ms).
  - **Phase 2 (`AbstractMoney`, `Money`, `WorkingMoney`, `Rate`, `Factor`, `Ratio` as `value` classes)**: Lombok crashed
    `javac 28-ea` (`AssertionError` in `Attr.visitVarType` on `Opening`), so only the 6 numeric classes were compiled
    with `--release 28 --enable-preview`. All 5 concrete types reported `Objects.hasIdentity(...) == false`; under
    `-XX:-DoEscapeAnalysis` allocation dropped another 1–6% vs Phase 1 (`search` 13.11 → 12.54 GB, `stress` 7.64 → 7.16
    GB) and default-JIT allocation beat JDK 28 no-preview on `search` (10.23 GB) and `stress` (5.91 GB), but wall-clock
    medians stayed flat vs JDK 25 (`large-family` 1,259/1,263 ms, `search` 2,405/2,447 ms, `stress` 1,858/2,011 ms).
    Worth retrying once Lombok supports JDK 28+ (so callers emit `LoadableDescriptors` for field flattening) and
    null-restricted value types land.
