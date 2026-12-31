# Architecture

The packages under `com.jagsits.financial` and their main types, the rules between them (Package rules), and the design
choices that need their reasons kept; the code has the rest.

## Principles

- Tax reads what a flow is (its tax character), never which account it came from.
- A calculator gives the same answer on its own page as inside a projection: it takes everything as input and never
  reads the plan.
- The projection is dumb about the law a calculator applies: it reads the calculator's own figures (its response, or a
  `@JsonIgnore` figure the calculator gives for the projection) and never works out again what the calculator works out,
  not even a part of a return's lines (a trust's income, a share paid out of income, a gain's inclusion). Where it needs
  a figure the calculator doesn't give, the calculator gives it; reviews check for it.
- Numbers are data (the reference files), rules are code.
- Every flow has a real date: no mid-year approximation.
- A run is single-threaded and deterministic; searches and simulations run many at once, each with its own state.
- Everything is explainable: each year's flows in the order booked (`YearTrace`), and the tables each amount read.
- Lifetime, not year by year: a goal counts the household's tax, personal and corporate, through the last death, so tax
  can't be deferred forever or hidden in a corporation. One goal; everything else is a constraint.
- Checked against independent sources (ESDC, CRA's worked examples), not only against itself.

## Overview

One stateless Spring Boot application serves four entry surfaces — the Vue 3 SPA, the MCP server, the `cfo` CLI, and
direct REST callers — from a single set of endpoints, OpenAPI contracts, reference tables, and Markdown guide sections.
The UI performs no financial math; all numbers, flags, and form-line citations come from the API. Optional local JSON
storage (`plans/`, `books/`) lives only in `app` and is the only place `accounting` hands opening balances to
`planning`.

```mermaid
flowchart TB
    subgraph clients["Entry Surfaces"]
        SPA["Vue 3 SPA (Plan, Books, Calculators, Guide)"]
        MCP["MCP Clients (/mcp)"]
        CLI["cfo CLI (sh + curl)"]
        REST["Direct REST Callers"]
    end

    subgraph appLayer["app (HTTP, MCP, Metadata, Local Storage)"]
        Controllers["REST Controllers (/api/v1/*)"]
        McpServer["app.mcp (CalculatorTools, PlanTools, Resources)"]
        OpenApi["app.openapi (/v3/api-docs)"]
        Sources["SourcesController & AmountPaths"]
        Guide["app.guide (Markdown / HTML + live ref figures)"]
        LocalFiles["LocalPlansController & LocalBooksController (optional)"]
    end

    subgraph engine["Engine"]
        Planning["planning (Projection, Stress, Optimizer)"]
        Accounting["accounting (Reconcile, Compliance, GIFI)"]
        Calculators["Calculators (Personal, Corporate, Shared, Estate)"]
    end

    subgraph data["Data & Docs"]
        RefData["reference/*.json (tax tables, rates, limits)"]
        GuideMd["guide/{area}/{section}.md"]
        Disk["plans/ & books/ (git-ignored JSON)"]
    end

    SPA --> Controllers
    SPA --> Sources
    SPA --> Guide
    SPA --> LocalFiles
    CLI --> Controllers
    CLI --> Guide
    REST --> Controllers
    MCP --> McpServer

    Controllers --> Planning
    Controllers --> Accounting
    Controllers --> Calculators
    McpServer --> Planning
    McpServer --> Accounting
    McpServer --> Calculators
    McpServer --> Guide
    McpServer --> Sources

    OpenApi -. "generates schema.d.ts" .-> SPA
    OpenApi -. "generates ToolSchemas" .-> McpServer
    OpenApi -. "syncs commands.tsv" .-> CLI

    GuideMd --> Guide
    RefData --> Guide
    RefData --> Calculators
    RefData --> Planning
    LocalFiles --> Disk
```

## Calculators match CRA

Requests and responses everywhere, the projection's included, are shaped by the government's forms, not by an
implementation of our own (docs/api.md, Shaped by the government's forms). A calculator takes and returns amounts as CRA
defines them: one field per form line or slip box, named after it, with the line in `@FormLine`
(`personal.tax.T1Income`: total income by T1 line). Totals and roll-ups are a calculator's results or the projection's,
never a calculator's inputs: the projection maps what it books (tax characters) onto the lines (`HouseholdTax`) and sums
them as its reports need.

A province's part of a result is on its own form (ON428, T3ON, Schedule 500 and Schedule 5), with lines and programmes
only it has, so it's an interface of what every province has (`PersonalTax.Provincial`,
`PersonalTaxEngine.ProvincialEstateTax`, `ProvincialPartI`, `payroll.PayrollTax`), and each province's own record
carries its form's lines and its own amounts (`OntarioTaxAmounts` with its `Credits`, `OntarioEstateTaxAmounts`,
`OntarioCorporateTaxAmounts`, `OntarioEmployerHealthTaxAmounts`), its `_type` the province. Shared code reads only the
interface; nothing shared names a province's form or programme. A single shared amount that each jurisdiction's own
statute defines (the provincial child benefit, a LIF's maximum, probate's value and tax) is `@StatuteByJurisdiction`:
each jurisdiction's rules name the statute where they work it out (`OntarioChildBenefit.annual`,
`OntarioEstateAdministrationTax.tax`, each `LockedInJurisdiction`), not the shared record. Likewise
`@FormLineByJurisdiction` for a line each jurisdiction's form has (`OntarioTaxAmounts.tuitionClaimed`).
`ProvincialRulesTest` checks all three: shared code names no province's class but its config, nor the province or its
forms in its text (each area's province's strategy is a bean of the province's own config, `OntarioTaxBeanConfig`, the
area's config collecting them into its `ByProvince`; `app.ProvincesBeanConfig` imports each province's root config), a
province's form lines and statutes (`Form` and `Act` say whose) sit on its own classes (or its constant of an enum of
jurisdictions), and every amount marked so has its statute in each jurisdiction's rules. Where a federal form sets the
steps for every province (T4127's TCP, T4, V1, V2, S and T2), the result keeps them as one record, named as CRA names
them. A request's part that only a province asks is the same the other way
(`SalesTaxCreditsRequest.ProvincialResidence`, Ontario's `OntarioResidence`): its `_type` the province, which Jackson
reads through `common.ProvincialTypes` (the province's type is the base's named for the province, so the base lists
none) and the MCP schema lists through the same; a province's benefit paid with a shared one is a province-typed part of
the result (`SalesTaxCreditsResponse.ProvincialBenefit`, Ontario's `OntarioTrilliumBenefit`), each province's strategy
building its own. The plan's own such part (`Taxpayer.provincialHome`, Ontario's `planning.person.OntarioHome`) has the
request part's fields and `_type`, so the projection carries it to the request as its JSON, naming no province.

### One entry point

A calculator has one entry point: `Response calculate(Request)` beside `tablesUsed(Year)`, the same for its endpoint,
the projection and its specification. A calculator whose engine sits on a hot path (personal tax in a search) keeps that
engine behind its entry point, named as its engine, never a second API; any batching a hot path needs is a request
covering more (a year, many cases), gated on `tools/benchmark/counts.sh`.

Corporate tax's `tried(request, tried)` and personal tax's `optimized(request, estateGiftsClaimedByEstate)` /
`optimizedAndGiven(request, estateGiftsClaimedByEstate)` are the exceptions beside the elections' own (`optimized`,
`calculate(Elected)`, `corporate.tax` and `personal.tax` below), and their reasons are kept. For personal tax, the T1
form has no field for what an estate's T3 claims of its gifts, and the pure T1 calculation reads only `estateGifts` and
`giftsClaimed`; only the optimizing lost-gifts raise needs each estate's T3 claim so it keeps that share for the T3 and
counts the rest of `carriedForward.estateGifts` lost. `optimizedAndGivenForTrial` is the same filing for a trial nothing
reports (the loss carried back's proofs file a household's returns hundreds of thousands of times): what's given carries
the choosing run's marginal rates, so the complete request isn't filed again where the choosing run already has its
exact returns. For corporate tax, the value at death's search (`WindUpGroups`, a s. 88(1) route not given) works each
way with the wind-up's split as the request gives it for the route it files, each corporation the ways tried reach
(`tried`: each subsidiary whose way is tried and every corporation it winds up into, up to the top parent) taking the s.
83(2) election (T2054 line 100) and the s. 89(14) designation at most what its own deemed dividend leaves, where the
route filed, a route listed beside the open ones among them, is refused past it (docs/model/shares-at-death.md,
Conventions). Nothing else can say so exactly. The request can't: the election is a fact of the route filed (s. 83(2)
elects "in respect of the full amount of the dividend"; on the winding-up dividend itself s. 88(2)(b)(i) makes the CDA's
portion one separate dividend, so a smaller election is a dividend declared before the winding-up,
docs/model/corporate-tax.md), and no fact of a return names a cap for a route not filed; a field electing s.
88(2)(b)(i)'s whole portion would pay the CDA's, not the election given. The caller can't cap the election before the
call: the way's deemed dividend is on the payout the calculator chooses (all it has after its tax and the refund on its
taxable part, which the election moves), known only from the call that refuses it, and a cap from a first call without
the election, or a short iteration, takes another path through the payout's rounds (the refund's lines are in whole
dollars, so the rounds needn't settle on one cent: `withoutPayableSteps`), so it isn't shown to reach the same cent. A
policy chooses an election left out, not how one given is read (docs/api.md, Policy names). So the switch is the
calculator's: `calculate`'s steps with `WindingUp.refused`'s split checks off for the corporations named, the payout's
kept.

The projection reads the response; where it needs more than one figure (a pension's monthly schedule, its amounts in
pay, a survivor's basis), the response carries it for the period asked, rather than the projection calling the
calculator's steps. What's only the law's constants and the maximums it publishes (an earliest and latest age, the full
residence years, a published maximum indexed by period such as `OasRules.fullPensionFrom75`, the figure of the law and
not of a person) is a small rules lookup apart from the calculator, used by validation, normalizers and the calculators
that need such a figure with no person to ask for. A request that needs what a later step works out is built with what
the plan has and completed there with `toBuilder()` (`CppRequests.cppPension`, by the household's income projection).

Each calculator's request is built from a plan in its `<Calculator>Requests` class (`pageRequest`, for a page's Fill
from plan), which also holds the projection's own builder where one exists; the others are built where they're worked
out (GIS's `GisApplicants`, the RRSP's books, household payroll). Their checks: docs/testing.md, The projection's use of
the calculators.

### Validation

Calculators validate nothing: `calculate` takes a valid request, and the edges validate once. The endpoint and the MCP
tool normalize, validate and then call `calculate` (one `<Name>Normalizer` per calculator, a
`common.validation.RequestNormalizer` that both use, each a `ValidatingNormalizer`: it fills what validation needs, such
as the year, then validates; no `@Valid`); the projection validates the plan once and builds each request from it, the
plan's checks and the calculator's sharing their rules (`PensionRules`). So no calculator needs a second, unvalidated
entry point for speed.

A validator checks the request's own facts and the reference tables, never a calculator or engine: a rule on a figure
the calculation works out goes into `calculate`, at the step that has it, and where the law refuses a case on such a
figure the response says so. A fact a validator needs that the request works out from its own fields is the request's
method (`ProjectionRequest.getCorporationsWoundUp`), never a helper beside the calculation.
`ArchitectureRulesTest.validatorsCalculateNothing` holds it (its Javadoc has the allowlist), and
`rulesAndTablesCalculateNothing` keeps the reference data (`*Rules`, `*Tables`) a lookup.

Where a calculator's refusals gather across its constraints and its calculation (docs/testing.md, Reference models: R0 ∪
R1), its normalizer gathers them, in `ValidatingNormalizer.validate`: the RESP's (`DefaultRespNormalizer`), where the
constraints refuse only what the law refuses of the year's transactions, asks the calculator what calculating refuses
(`RespCalculator.refusals`, not an entry point) of the request with those transactions read as not made. A shape error
stays validation's alone.

A mapping that builds a request the calculator wouldn't take is guarded in tests, not at run time: each calculator's
requests test, and a validating wrapper of each calculator bean in the test configuration (docs/testing.md, Scenarios).

```mermaid
flowchart LR
    subgraph callers["External Callers"]
        Endpoint["REST Endpoint"]
        McpTool["MCP Tool (CalculatorTool)"]
    end

    subgraph planBuild["Central Plan-to-Request Mapping"]
        Plan["DatedPlan / Year State"]
        ReqBuilder["*Requests (central builders)"]
        FromPlan["FromPlan (POST /projections/calculator-requests)"]
        CalcPage["Vue Calculator Page (Fill from plan)"]
    end

    subgraph calc["Calculator Vertical"]
        Norm["ValidatingNormalizer (normalize + validate once)"]
        Electing["Electing*Calculator (5 Electing* wrappers; Policy + common.solver)"]
        Pure["Default*Calculator (pure; Elected request, no validation)"]
        Prov["ByProvince (e.g. Ontario* strategy)"]
        Tables["ReferenceData (tax tables & limits)"]
    end

    Endpoint --> Norm
    McpTool --> Norm
    Norm --> Electing
    Norm -. "non-electing calculators" .-> Pure

    Plan --> ReqBuilder
    ReqBuilder -->|"projection calls"| Electing
    ReqBuilder -. "non-electing calculators" .-> Pure
    ReqBuilder -->|"pageRequest"| FromPlan
    FromPlan --> CalcPage
    CalcPage -->|"POST /api/v1/..."| Endpoint

    Electing -->|"writes chosen elections & files"| Pure
    Pure --> Prov
    Pure --> Tables
```

Five electing calculators are wrapped by `Electing*` (`PersonalTax`, `CorporateTax`, `Hst`, `RealProperty`, and
`SharesAtDeath`); `EstateIncomeTax` delegates its `T3Policy` to `PersonalTaxEngine` directly, and the remaining
calculators expose their pure `Default*` implementation directly. For the full 29-calculator inventory and how each is
verified, see [docs/model/README.md](model/README.md).

### Caches

A calculator is a pure function of its request and the year's tables, so it caches nothing itself
(`ElectingCorporateTaxCalculator` holds bounded Caffeine caches `unpaidCache` and `roomsAtZeroCache`,
`maximumSize = 1_024`, for zero-payout wind-ups and zero-payout CDA/GRIP rooms during its election searches). A cache
sits at a caller, or as a decorator around one calculator's interface (a bean wrapping it, keyed by the whole request),
and only where `tools/benchmark/counts.sh` shows the same request arriving many times; most repetition goes first by a
request covering more (a schedule for the period asked rather than a call a month). A cache is one of three kinds, each
kept by the object whose life is the cache's, never a Spring scope: a stress request's or a search's runs go on threads
of their own, and a cache shared by them all lets one run's answers push out another's.

- Shared by every request, for the app's life (the marginal rates, `InflationIndexes`, `TablesByYear`, `PreparedPlans`):
  Caffeine's (`com.github.ben-manes.caffeine`), bounded, never a hand-written map or Spring's `ConcurrentLruCache`; each
  with a test that changing any field its result depends on changes what it returns, the guard against a stale key.
- A calculator's answers kept for one caller by the whole request, as long as the caller lives (a projection, a run, a
  year of a run): a `RequestCache`, its test the guard for them all, the request's every field in its equality. Past its
  limit it lets go of the request asked longest ago, an order kept under a lock, each answer worked out once outside it
  (`SingletonSupplier`): not Caffeine's, whose eviction samples a frequency sketch of the requests' hashes (an enum's
  hash differs from one JVM to the next) and admits at random, so a run that outgrew its limit asked its calculator a
  different number of times each run (the `stress` case's capital property calls, about 0.1%).
- What one computation works out once and reads again (a capital property call's holdings, a year of GIS's filings, a
  run's suspended losses): a plain map, held by that computation and gone with it, on one thread; Caffeine's lock and
  bookkeeping would buy nothing. One keyed by less than all its result depends on says so where it's kept.

The caches' naming and what `ConventionRulesTest` checks of it: docs/code.md, Spring.

### Inside a calculator

A calculator is shaped like CRA's forms too: one class per form or schedule (the T1's steps, Schedules 2, 3, 7, 8, 9 and
11, T1032, T2204, ON428, ON479; the T2 and its Schedules 1, 2, 3, 4, 6, 7, 53, 89 and 500; T4127's steps), each working
out its own lines from its inputs, so an amount on a notice of assessment traces to one class. Two limits. The statute
is the authority and the form only the structure: each form's class computes what the law says, keeps the form's line
numbers for tracing, and says where the form departs from the Act (CRA's per-line rounding, Schedule 2's C(a), ON428's
chart, T2204's floor). And what no form holds stays above them: the household's choices (who claims the spouse amount,
donations, the dependants, the pension split; a medical expense's claimant is its payer, a fact of the request), worked
by a coordinator that fills the forms in for each option. The tax engine is hot (the optimizer runs it thousands of
times a search), so splitting it is gated on `tools/benchmark/counts.sh`. A calculator takes this shape first, as a
restructure with the dumps identical and the API unchanged, before its reference model and its fixes.

### A year's changes

A year's changes land in three places. Amounts are the year's reference files, and a rule built with its parameters
there (a rate, a switch such as `infirmSpouse`) changes as data, so most years need no code: a rule a later year
introduces is one whose amount is nil before. A change of structure (a new credit, a new schedule, a line renumbered) is
code: where two offered years differ, the year's file names the rule's variant and the engine picks its strategy where
the file is read, as it picks a province's, never an `if` on the year inside a calculation; each form's class names the
form version it implements in its citation (`citations.json`). The yearly re-check (`tools/citations/`) compares the new
year's forms with last year's, line numbers and labels, and each difference becomes a data change, a rule change or a
new version. Projected years past the last published one take that year's structure with indexed amounts.

### Reference models

A calculator can have a reference model under src/test (a `specification` package in the calculator's own:
`personal.benefit.oas.specification`): the same rules written a second time from the law, isolated from the
application's code outside `common` (`SpecificationIsolationTest`) but through one adapter class per model. How they're
built and used: [docs/testing.md](testing.md).

## How a projection runs

`ProjectionController` → `ProjectionEngine` (`DefaultProjectionEngine`, which reports; `PlanProjection`, a bean of its
own, runs the plan, steps 1 to 4: `PaidIncomes` works out the incomes and their flows, `PaymentRounds` reruns the plan
until the corporations pay what's asked of them, `YearRunner` runs the years, `PlanEstates` works out what the deaths
leave; the calculator prefill requests from a plan (`POST /api/v1/projections/calculator-requests`) and the bands' fill
targets, are `FromPlan`'s, on the same `PlanProjection`):

1. Resolve defaults and mixed ids (`IdResolution`), then validate once.
2. Work out the plan's calendar (`planning.event.LifeEvents`, through `PlanEvents`): births, unions, retirements,
   deaths, pension starts, RRIF/LIF conversions (each on December 31 of the year its rule's PlanDate falls in, dated
   from the people's events; none for an owner who dies first), corporations closing. Everything else takes its dates
   from it.
3. Collect each vertical's dated flows through its `FlowContributor` (budget, debts (`DebtFlows`), life insurance,
   shareholder debts, spousal loans, freeze subscriptions, incomes, sole proprietorships (`BusinessFlows`), real
   property (`RealPropertyFlows`), share-class dividends (`PayoutFlows`), salary arrears) into `PlanFlows`.
4. Step year by year (`YearRunner`, a bean, each round in three steps: the opening, the funding's sources, the trades
   with each closing's wind-up and the pools; the corporations' run, apart from the household's or in step with it, a
   `CorporateRun`; and the household's). What reads the run as a year starts or ends (a freeze's TOSI, attributions and
   dividend limits, the corporations' year-end values) reads one view of it, `RunSoFar`, which the run (`RunningPlan`)
   keeps as it goes: what the corporations paid the household is none until the household's run starts. The household's
   `AccountSimulation` runs beside the corporations' `CorporateSimulation`. A corporation's room is its taxation year's,
   the one holding the day the household asks on (`CorporateFunding.capacity(id, day)`, kept by `LockstepFunding` for
   each of the corporation's years the household's year reaches, as are what it can repay on its loans and its draw
   limits, `DrawLimits`), and comes from its state at the end of the year before, but for the CDA, a running figure (s.
   83(2)(a)) each draw reads on its own day: the corporations' year runs day by day beside the household's (The CDA in
   step, below). When the household's year ends, the corporations finish it with the dividends it took, their rounds
   going on from the run already advanced. The household's split of a corporation's dividends of its year
   (`DividendSplit`) is in segments, one for each of the corporation's taxation years the household's year holds days of
   (one where its years end December 31), each with its own types by day, capital dividends, s. 185.1(2) election and
   other holders' parts, and assembled into the corporation's flows on its own (`LockstepFunding.assemble`); the
   calendar figures (the T5s) are the segments' added up. Each owner's books keep what the year's tax reads as flows are
   booked, by source: a corporation's totals (`CorporateBookedFlows`), a household's parts by source (`HouseholdIncome`:
   what each person received, each account's lines on its owners' returns, each corporation's dividends), each kept as
   of the flows that changed it. The year-end searches try a withdrawal as a change to its own source's part, not a
   rebuild of everyone's income.
5. Build the response: years, totals, milestones, warnings, the reference years used. A search asks for the
   `ProjectionOutcome` instead (the first shortfall, the end of plan, the totals, any solver that stopped short): the
   same figures, from each year's flows and the last year's report alone. Both read the first shortfall and the totals
   from the years' flows in one place (`ProjectionSummary.flowsInAll`) and the end of the plan from the last year
   (`ProjectionSummary.endOfPlan`); their warnings come from one list of sources (`DefaultProjectionEngine`'s
   `WarningSource`), the response taking all of them, the outcome only those a solver's warning comes from.

The rounds of a run nest, each on `common.solver.FixedPoint`, and each owns its own state. The trust rounds
(`TrustRounds`, at most 8) run the plan with what the trusts paid and earned as the round before found it, one immutable
`TrustRoundState` (with its rollouts' distributed shares' costs, which a first death's shares read), each round building
the next from its trusts' years (`TrustProjector.project`) until one finds what it ran with. Within each,
`PaymentRounds.settle` reruns the plan (at most 8 runs) until the corporations pay what's asked, carrying from one run
to the next the payments' caps and `PaymentRounds.Carried` (the draw limits, the dividend elections, what the trusts
were paid, the closings' payouts, the first deaths' shares at death: their gains and the spouse's costs, `FirstDeaths`,
the earlier estates' shares redeemed, `EarlierRedemptions`, and the returns reassessed across year ends,
`YearsReassessedAcross`), made afresh for the first trust round and handed by each settling to the next
(`PaymentRounds.Left`: a later trust round then runs the plan once where it moves none of them, not every payment round
over; what only tightens, a cap, a draw limit, a capital election, keeps what an earlier trust round set as it keeps an
earlier run's); these stay mutable, as a run writes them as it goes (`LockstepFunding` tightens the draw limits, the
corporations' rounds record the CDA they quoted). The corporations' own rounds (each year's tax payments, a wind-up's
dividends) keep theirs within the year. The estates are worked once the rounds are done.

```mermaid
flowchart TB
    Req["ProjectionRequest"] --> Norm["PlanNormalizer (in-place defaults + validate once)"]
    Norm --> Cal["PlanEvents → DatedPlan (LifeEvents calendar)"]
    Cal --> Flows["FlowContributors → PlanFlows & PaidIncomes"]
    Flows --> TrustLoop

    subgraph TrustLoop["TrustRounds (FixedPoint, max 8)"]
        subgraph PayLoop["PaymentRounds (FixedPoint, max 8)"]
            YR["YearRunner (year by year)"]
            HH["AccountSimulation (Household)"]
            LF["LockstepFunding (in-step CDA quotes & cohorts)"]
            Corp["CorporateSimulation (CohortRounds)"]
            YR --> HH
            HH <--> LF
            LF <--> Corp
        end
        TP["TrustProjector.project (T3s & payouts)"]
        PayLoop --> TP
    end

    TrustLoop --> Estates["PlanEstates (final returns, probate, shares & property at death)"]
    Estates --> Resp["ProjectionResponse (years, totals, milestones, warnings)"]
    Estates --> Out["ProjectionOutcome (for Optimizer & StressEngine)"]
```

### The CDA in step

A capital dividend is one only as far as the CDA immediately before it becomes payable, that day's own funding sale
among it (docs/model/corporations.md). Run whole years one after the other, the household's draws are typed before the
corporation's gains are known, and a rerun of the plan to agree moves the room by at most the untaxed share of what it
changed sold: cents took many runs and some plans never settled. So the corporations run in step with the household
within the year (`LockstepFunding`, between `YearRunner` and `CorporateSimulation`):

```mermaid
sequenceDiagram
    participant YR as YearRunner / Household
    participant LF as LockstepFunding
    participant CS as CorporateSimulation
    participant CYR as CorporateYearRun

    YR->>LF: startHouseholdYear
    LF->>CS: open each corporation's OpenYear
    loop Each household payment day t
        YR->>LF: dayStarted(t)
        LF->>CS: drawnBefore(t) (assembled draws so far)
        opt t is after nextLastDay (non-Dec-31 fiscal year end)
            LF->>LF: freezeClosing(taxYear)
            LF->>CS: closeBefore(t) (settle cohort rounds, open next year)
        end
        LF->>CS: advance open years to t
        YR->>LF: quote CDA room R(T) on t
        LF->>CYR: copyForQuote() through t (read-only TradeQueries)
    end
    YR->>LF: yearEnded
    LF->>CS: close remaining cohorts ending by Dec 31
    LF->>YR: CorporationsYear + checkFrozen + retyped dividends
    YR->>YR: DividendLedger.retype (prior-year parts first if fiscal year crossed Jan 1)
```

| Invariant                                                                                   | Who enforces it                                                                                        |
|---------------------------------------------------------------------------------------------|--------------------------------------------------------------------------------------------------------|
| CDA on any day matches T2 Schedule 89 at year end                                           | `CdaByDay` + `CdaBeforeDividendsRulesTest`                                                             |
| Household payment days never move backwards                                                 | `LockstepFunding.dayStarted` & `PoolUse` (throws on regression)                                        |
| A closed taxation year is never quoted or asked for capacity                                | `CorporateSimulation` & `LockstepFunding` (`capacity`, `loanRepayable` throw)                          |
| Quoting/copied runs never mutate the shared trade record                                    | `CorporateYearRun` reads `TradeQueries`; `publisher` is `null` on `copy()` / `copyForQuote()`          |
| A year's corporate draws are only applied once the year's flows are given and before finish | `CorporateYearRun.Lifecycle` (`NotStarted` → `Running` → `Finished`)                                   |
| A frozen closing segment matches what its cohort closed with                                | `LockstepFunding.freezeClosing` & `checkFrozen` before `DividendLedger.retype`                         |
| Capital dividends drawn past the settled CDA are retyped to taxable inside rounds           | `OpenCorporateYear.retype` (type moves no cash, so rounds end); `DividendElections.agree` checks after |
| Non-December fiscal year draws carry cleanly across calendar year ends                      | `EarlierDraws` + `DividendLedger.inSegments` + `DividendTyping` per `TaxYear`                          |

- **The calculator's figure on any day.** `CdaByDay` is the corporate tax calculator's one walk of the account by day,
  which `T2Schedule89` reads at the year end and `CorporateTaxRules.cdaBeforeLastDividends` reads on the days through
  one of the year (`CdaBeforeDividendsRulesTest` holds them together on every day of the corporate tax scenarios). The
  projection gives it the days its run booked (`CapitalDividendAccountDays`, kept by `CorporateBookedFlows` as its flows
  are booked) and never works the account out itself (Principles).
- **The run advanced, not rerun.** `CorporateYearRun` is resumable (`start`, `advanceTo`, `finish`; `run` is the two).
  `CorporateSimulation.startHouseholdYear` opens each corporation's year as the household's starts (its `OpenYear`: the
  year prepared, its first round's run and the run its quotes are read from) and `advance` brings the open year holding
  the day to each month's first day with the household's draws booked so far (`AccountSimulation.drawnSoFar`, assembled
  as the year's end would, `LockstepFunding.drawnBefore`); the household names its day as each starts
  (`CorporateFunding.dayStarted`), and a household day that goes back throws (`LockstepFunding.dayStarted`), as
  `PoolUse` refuses a dividend typed before one already typed. The year's first round goes on from the advanced run
  where its applied days are the year's (`CorporateYearRun.replan`), else runs from the start, as a corporation whose
  draws can't be known before its year ends does (`DrawnBefore.unknown`), and a closing year.
- **A year closing inside the household's year (non-December-31 year-ends).** A corporation with an off-calendar fiscal
  year (e.g. June 30) keeps its `OpenYear` open across calendar years, carrying earlier-year flows and learning its
  second calendar year's payroll as the new year opens:
  - *Closing cohorts in date order:* the simulation tracks the earliest open year-end (`nextLastDay`, December 31 when
    all years are calendar years). On the household's first payment day after it, `LockstepFunding` freezes the closing
    segment (`freezeClosing`, requiring every day to be typed), `closeBefore` settles each cohort ending before that day
    and opens its members' next taxation years immediately so quotes on that day read the close; `yearEnded` closes the
    remaining cohorts ending by December 31. Quoting or asking capacity for a closed taxation year throws.
  - *Segmented dividend splits & retyping:* `DividendLedger.inSegments` splits a household year's dividends by corporate
    taxation year so pools (`DividendTyping`), declared amounts (`FundingTiers`), and s. 185.1(2) elections stay
    isolated per taxation year. Year-end checks each frozen segment (`checkFrozen`) before applying any retyped capital
    dividends (`DividendLedger.retype`); parts dated in the prior calendar year are retyped in the prior year's books
    (below). Year-start decisions for a day after an unclosed fiscal year-end size from `LastRunPools.openingOf` and
    converge across plan rounds.
  - *Carry-over of earlier draws & shareholder loans:* when a taxation year stays open across December 31,
    `EarlierDraws` carries its pool use, declared dividends, capital returned, and loan repayments into the next
    household year. Loan sources for off-calendar corporations read per taxation year (`LoanRoom.byTaxationYear`), and
    unpaid loan shortfalls (`LoansNotRepaid`) are warned at the close of the taxation year holding the shortfall day.
  - *Cross-cohort trusts & inter-corporate loans:* `TrustPayoutsByDate` decides each calendar year's corporate trust
    payouts from all receipts dated in that calendar year (closed years, current cohort, and `LastRunPools` for later
    closes), including calendar-year trust income in the corporate taxation year holding December 31 (ITA s. 104(13)(a),
    (19)). `InterCorporateLoanBook` keeps each loan by calendar year and hands each side's taxation year its dated
    flows; if a later cohort's payment differs from what an earlier close assumed, `LastRunPools` records the settled
    payment and the plan reruns until both sides agree.
- **The day's quoting run.** A day `t` is never applied while the household can still book on it; it's quoted. The
  quoting run is a copy (`CorporateYearRun.copy`: its ledgers, booked flows and trades copied, the shared `TradeRecord`
  read, never written, since a trade it recorded would be a wrong denial elsewhere) of the run advanced to the month's
  start, applied through the days before `t` once a day, then copied for each total the day pays and applied through `t`
  with that total paid as cash: a capital dividend's type moves none of its cash, so the room `R(T)` depends on the
  day's total alone. Quotes are kept by corporation, day and total (`LockstepFunding`). The quote's run key is the tax
  payments the year's return requires as far as known as it starts: this run's opening and the year's own refund and tax
  from the last run, through `LastRunPools`, which also gives what only the year's end finds (`foundLater`: losses
  deemed nil by a later acquisition, a wound-up subsidiary's parts). Several corporations on one day are quoted payer
  first (`OwnershipGraph.payersFirst()`), each its own `R`.
- **Sizing without a search.** `R` rises by at most the untaxed share of a cent sold per cent paid and falls by any
  amount on a loss, so whether a draw `x` is past `R(T₀ + x)` is one-way in `x`: `FundingTiers.atItsOwnTotal` takes the
  room before it where it fits the room at its own total, one quote, and a `common.solver.Threshold` search from it
  where it doesn't. Typing reads `R` at whatever was drawn, so the law holds where a search left a cent.
- **The in-year retype, and why the rounds end.** The quote's room depends on the instalments, the instalments on the
  year's own dividend refund (s. 157(3)(b)), the refund on the draws the room sized: a loop no rerun of the plan closes.
  A capital dividend past the CDA is the year's to settle, so the corporations' rounds settle it: a round whose run paid
  what its return requires and whose return finds a day's drawn capital past the account moves that much to taxable in
  its flows (`OpenCorporateYear.retype`) and goes again. Not after the step, which closes state, files returns and
  writes the shared trades, none of it undoable; inside the rounds, since a type moves no cash. While a round's run key
  stands, capital only moves to taxable (each pass a cent at least, so the passes end); where the key moves the retype
  starts again from none, a round on other payments having sold another amount, but for the move the retype's own run
  makes after its days (a closing's tax settled at the close loses the Part III tax the retype took away, s. 184(2):
  starting again would bring that tax back, and the retype with it, for good), its tax payments and pay-ups the same, so
  its days' flows, sales and account are, and the retype stays the excess it read; and the keys end because within a
  year's rounds an instalment only rises (and the OBCA s. 38(3) limit only falls). The household follows at the year's
  end (`DividendLedger.retype`, each recipient's return reassessed as a superficial loss's rework is), its decisions on
  the old types standing, as a reassessment leaves them. A close in the household's year can reach a dividend of the
  year before (a taxation year ending on a day other than December 31 began in it): `CorporateRun.endYear` splits the
  retyped parts by the year they're dated in (`RetypedByYear`), the year before's retyped first in its own books, kept a
  year longer for it only where a corporation's year ends on another day (`AccountPlan.retypesReachTheYearBefore`,
  `DefaultAccountProjector`'s `EarlierBooks`: its dividend ledger, which reads the taxation year and the capacity it
  asked while its year ran and never asks the funding again, and the income they add), its returns reassessed as a
  superficial loss's rework of the year before is (known at the year just run's end, the difference owed with its
  balance), and its reported funding dividends replaced (`RunningPlan.retypedYearBefore`); its returns are reported as
  reassessed, as the year's own are and a superficial loss's rework's (`CarryBackBook.asReworked`: the returns shown are
  reworked), with the dividend as retyped on them: s. 184(3)(c) and (d)(ii) deem each holder to have received the
  separate taxable dividend when the original became payable, so it is that year's income, whenever the election is
  made, and the row's return agrees with its funding dividends. The tax it adds is paid with the next balance, in the
  later year's flows. Where the retype reaches a payment on a redeeming freeze, the year before's redemptions are
  settled again (s. 112(3)(a): `FreezeRedemptionTracker` keeps that year's log for it, under the same condition), that
  year ended and the year opened again from the state they leave, and the year's own redemptions settled again from it
  by the year's own books (`DividendTyping.resettleAfterTheYearBefore`), whose splits and gains they are, the year's
  returns reassessed with what that moves. The year before's split, made again once its year is over, reads the taxation
  years and capacities it asked while it ran (`DividendLedger`'s `AskedOf`), never the funding, whose year is the next
  by then. What the year had read of the year before's dividends before the close stands or is redetermined as any
  reassessment of the year before leaves it: the benefits paid on its income are redetermined
  (`SuperficialRework.recorded`), its instalments and the household's decisions on the old types stand. Every retyped
  part is one of the plan's own draws (`OpenCorporateYear` retypes the drawn capital dividends alone), so none is dated
  before the plan's start.
- **A trust's payouts to a corporation, in the rounds.** A corporation can be a beneficiary of a trust holding another
  corporation's shares (docs/model/trusts.md). Its receipts are `CorporateFlow.FromTrust` (a payer's dividends paid out,
  on the trust's receipt's day) and `CorporateFlow.FromTrustInvestments` (the trust's investments' income, December 31),
  cash into its account, the income part on its return. Each of the corporations' year rounds (`FixedPoint` in
  `CohortRounds`, beside the loans' flows) gathers the dividends the round's runs booked to trusts
  (`Counterparties.booked`), asks `TrustPayoutsToCorporations.paid` what the T3s pay of them, and gives each beneficiary
  its own (`OpenCorporateYear.receiveTrustPayouts`, part of its run key), adding to `changed` what a receipt moved. It
  asks on those receipts alone, never through `RoundTrustPaying.decided`, which merges in the year's known receipts
  (already among the runs' booked flows, so they'd count twice). The first round's key already holds the payouts of the
  dividends known as the year opens (class and pool dividends), so a year with nothing else to wait for agrees in its
  first round. Validation refuses corporations receiving each other's dividends in a circle through trusts, over every
  day's holdings (`TrustPaymentsNotCircular`), and `OwnershipGraph.payersFirst()` puts each payer before the
  corporations its trusts reach, so a beneficiary's receipts never move its payers' figures of the year and the round
  after the payers settle agrees. In step with the household, a draw on a class a trust holds pays the beneficiary its
  part on the draw's day: `LockstepFunding.drawnBefore` gives it its `FromTrust` flows of the draws before the day
  (`paidThrough`), as it gives a corporate co-holder its part, so its own quotes are made on the cash it has received;
  where a payer's draw days aren't known, the beneficiary joins `DrawnBefore.unknown` and its year runs at the year's
  end. What moves a beneficiary's payouts between plan rounds (the attributions' income parts, s. 75(2)'s) is among the
  plan rounds' comparisons, so a plan whose corporate payouts still move runs again, and warns `TRUST_PAYOUTS_UNSETTLED`
  where the rounds run out.
- **Loans between corporations, in the rounds.** A loan in `interCorporateLoans` runs both ways (an upstream loan's
  interest goes from subsidiary to parent's lender), so no payer-first order serves it. `InterCorporateLoanBook` works
  each loan's advances, repayments and December 31 interest on what the payers actually paid, and each round gives every
  corporation its loan flows and closing payoffs (`OpenCorporateYear.receiveLoanFlows`), adding to `changed` what a
  receipt moved, so the next round's receiver books what was paid. A year whose payers fund everything agrees in the
  first round; one that doesn't settle by the rounds' limit warns `CORPORATE_TAX_NOT_SETTLED`.
- **The agreement check.** `DividendElections.agree` compares each quoted day's capital dividends with the account the
  year's return found, once retyped: a declared or pool capital dividend's excess is elected (s. 184(3)); any other is a
  fault, the plan run again and warned of (`CDA_QUOTE_DISAGREED`), which the scenario checks fail on (`CdaRoomChecks`).
  A year all of whose capital dividends were typed against quotes reruns the plan for neither a fall (retyped) nor a
  rise (room left above what was drawn is lawful and stays in the account); a year run at its end keeps the last run's
  room and the rerun where its account fell below it, or rose on a day its capital dividends took all of it.

## Normalizing in place

A request is completed in place, not mapped to a second model: each vertical's normalizer fills its defaults and adds
what's implied, in the same types the JSON was read into; a field it fills has `findX()` for validation and the
normalizer and a `getX()` that throws until it's filled, for the engine. The alternatives were worse: a resolved type
per entity (every kind of account, income and policy twice; `Account` is sealed because its kinds all share
`planning.account`, and registers them with `@JsonSubTypes`, one class per `_type`), a resolved view per area, or
request records normalized into copies (the nullable components come back). The cost is that nothing in a type says it
was normalized, so a `getX()` too early fails at run time; contained while `PlanNormalizer` is the only way in, and past
it the projection passes a `DatedPlan`, which says so. Reconsider when the request and the engine's model need different
shapes (trusts as beneficiaries, a request format that changes on its own), when the optimizer wants an immutable model
shared across runs, or if run-time `getX()` failures show up.

`DefaultPlanNormalizer` completes a plan in ordered `NormalizationStep`s, each reading what earlier ones filled in from
the plan itself and sharing only the account ids taken and the warnings (`PlanCompletion`). A step fills only what's
empty and leaves the plan valid, so a normalized plan normalizes to itself with nothing added (`NormalizedTwiceChecks`).

A `PlanAmount` field is the same: it holds whatever type the JSON names, so one it doesn't allow is a validation error
reported with the rest (`<path>._type`), not a parse failure on its own. Its `getX()` gives the engine the type every
type it allows is (`Fixed`, or a capability: `Payable`, `ForPerson`, `Ahead`, `Gain`, `ForGisCeiling`), so no call
reaches a type that can't answer it; `ConventionRulesTest` holds each field's `@AllowedAmountTypes` to its getter, and
validation reads the amount as given (`findGivenX()`).

## Areas

The packages are grouped in areas by what they're for: `common`, the calculators (`payroll`, `capital`, `hst`, `realty`,
`personal`, `corporate`), `estate`, `accounting` (what happened), `planning` (the plan model, the projection, stress
cases and the optimizer) and `app`. The calculators depend only on `common` and each other; only `app` depends on the
plan. Within the plan, a person's side (`planning.household`) and a corporation's (`planning.corporation`) never depend
on each other, nor on the other's calculators. `accounting` and `planning` (what might) are siblings: they meet where a
corporation's actual balances become a plan corporation's opening, and only the app connects them.

The areas are packages in one Maven module, their boundaries checked by `ArchitectureRulesTest`, not Maven modules:
modules would check them at compile time and allow partial builds, but the scenario tests need the whole app anyway, and
the wiring (a parent pom, Error Prone and NullAway per module, reference data and scripts split) costs more than it
buys. Once the packages hold, each area becoming a module is mechanical, if reuse or build times ever call for it.

The repository, the package root `com.jagsits.financial` and the pages' storage keys (`financial-planning.*`) keep the
app's earlier names.

```mermaid
flowchart TB
    App["app (REST, MCP, OpenAPI, Guide, LocalPlans/Books)"]

    subgraph planningArea["planning"]
        Opt["planning.optimization"]
        Sim["planning.simulation"]
        Proj["planning.projection (+ projection.trust) & planning.shareholder"]

        subgraph sides["Isolated Sides (never depend on each other)"]
            HH["planning.household"]
            CorpPlan["planning.corporation"]
        end

        SharedPlan["planning shared (common, person, event, flow, account, investment, funding, business, trust, ...)"]
    end

    Acct["accounting (reconcile, compliance, gifi)"]

    subgraph calcArea["Calculators (never depend on planning)"]
        Estate["estate (probate, T3, property & shares at death)"]
        Personal["personal (tax, benefit.*, registered, tosi, attribution, shareholder)"]
        SharedCalc["shared calculators (payroll, capital, hst, realty)"]
        Corporate["corporate (tax, association)"]
    end

    Common["common (Money, TaxYear, solver, validation, reference, form, ByProvince)"]
    Province["Provincial Plugins (Ontario* via ProvincesBeanConfig)"]

    App --> Opt
    App --> Sim
    App --> Proj
    App --> Acct
    App --> calcArea

    Opt --> Sim
    Opt --> Proj
    Sim --> Proj

    Proj --> HH
    Proj --> CorpPlan
    Proj --> SharedPlan
    Proj --> Estate

    HH --> SharedPlan
    HH --> Personal
    HH --> SharedCalc

    CorpPlan --> SharedPlan
    CorpPlan --> Corporate
    CorpPlan --> SharedCalc

    Acct --> Corporate
    Acct --> Common

    Estate --> Personal
    Estate --> Corporate
    Estate --> SharedCalc

    Personal --> Common
    SharedCalc --> Common
    Corporate --> Common
    SharedPlan --> Common
    Province -. "implements ByProvince strategies" .-> Common
```

## Package rules

Each area (Areas, above) is a set of verticals; a vertical owns its request model, calculation, validation constraints
and bean config. The calculators are `personal.tax`, `personal.benefit.*`, `personal.registered`, `personal.tosi`,
`personal.attribution`, `personal.shareholder`, `corporate.tax`, `corporate.association`, `hst`, `payroll`, `capital`,
and `realty`: they take what they compute from as input, never the plan. `hst`, `payroll`, `capital` and `realty` are
shared by both sides. `estate` is calculators too, the one area besides `planning` that uses both the personal and the
corporate ones. `accounting` uses only `common` and `corporate`; it and `planning` never use each other (the app
connects them). Within `planning`: a person's side (`planning.household`: incomes, accounts, drawdown, its `projector`)
and a corporation's (`planning.corporation`: its `model` and `projector`) never depend on each other, nor on the other's
calculators; what both own or use is the plan's shared packages (`planning.common`, `person`, `account`, `investment`,
`budget`, `business`, `property`, `debt`, `insurance`, `flow`, `event`, `funding`, `stress`, `trust`), depending on
neither side; only `planning.projection`, `estate` and `planning.shareholder` combine the two sides, and only
`planning.optimization` (searches over a plan's decisions), `planning.simulation` (a plan run under other markets and
deaths) and the app use `planning.projection`; only the app uses `planning.optimization`, and only it and
`planning.optimization` use `planning.simulation`. A shared package that needs something from a side declares an
interface for it and the side implements it (`payroll.IncomeTaxWithholding`, `planning.common.AmountTables`). Endpoints
follow the areas (`/api/v1/personal/...`, `/api/v1/corporate/...`, `/api/v1/estate/...`; the plan's top-level). Package
names are one word and singular. A vertical's sub-packages (`planning.projection.validation`,
`planning.projection.trust`) are its own: other verticals use only its top package (each of `common`'s sub-packages is a
vertical of its own). `planning.shareholder` is what's about people owning corporations (TOSI, the corporate attribution
rule, freezes, share values at the last death, shareholder loans, class dividends): only the projection uses it, and it
takes the parts of the plan it reads, never the request. Every calculator is a `common.reference.Calculator`: it says
which tables a year reads (`tablesUsed(Year)`), and its endpoint offers the years it computes (`GET …/years`); its
config declares it as a `common.tool.CalculatorTool` too, the MCP server's tool for it (`app.mcp`, `app` below), and a
new calculator's goes in `McpServerTest`. `ArchitectureRulesTest` (ArchUnit) checks these rules — including
`everyControllerAndCalculatorHasABean`, verifying every `*BeanConfig` is transitively imported by `CfoApplication` and
every `@RestController`, `@RestControllerAdvice`, and public `Calculator` has a `@Bean` on one — `TestPackageRulesTest`
that no test in a calculator's package (reference models included) depends on `planning`, and `tools/pages/lint.mjs` the
pages' (docs/ui.md).

Design rules that cut across packages:

- Tax reads tax characters (`planning.flow.TaxCharacter`), never flow classes or account types. Contribution room reads
  what each account took (a deposit can be refused).
- Dates come from the plan's calendar (`planning.event.LifeEvents`: `isAlive`, `diesIn`, `getRetirement`, `isConverted`,
  ...), never from ages, rule ages or `closeDate`. Who is whose spouse is derived (`findSpouse`, `maritalStatus`), never
  stored.
- An account's class, not `AccountType`, says what it is, and answers what differs by kind (`holderShares`,
  `heldByPeople`, `depositCharacter`, `paysInterest`) instead of callers testing it with `instanceof`; a class covering
  two types is two classes (`ChequingAccount`, `SavingsAccount`). The enum is descriptive (JSON, reports, return
  assumptions).
- New drawdown options are a part of `Drawdown` (a source's use, an income target, a `ConversionRule` subtype) plus a
  policy in `planning.household.drawdown`; the household's projector sees only the policy interfaces.

## `common`

- `common` (what the calculators read too, so dividends by type, yields and frequencies stay here): `Money`, `Ratio` (a
  share figured from amounts, a quotient of money or working figures, held exactly as whole numbers: not a
  `WorkingMoney`, which is an amount cut at ten decimals at each step, so a share of a share divided at each step can
  leave an amount exactly half a cent from a line's cent a hair under it, and the line writes it down), `Units` (a count
  of shares or units, whose part of another is an exact `Ratio`), `Rate`, `Years`, `TaxYear` (a taxation year's first
  and last days, ITA s. 249(1): a corporation's fiscal period, a person's and a trust's calendar year as
  `TaxYear.calendar`; the one place a year's days are worked out, for every package that reads them), `InflationIndex`
  (`ConstantIndex`: one rate every year), `Jurisdiction` (sealed: `Federal` or a `Province`, so a province is added to
  `Province` alone), `ByProvince` (an area's strategy for each province), `Deflatable`, `LawChanges`, `TimeLimits` (a
  due day past the jurisdiction's holidays) and `DueDay` (a return's or balance's due date and payment date),
  `InstalmentBases` (an individual's instalment bases, a tax each: Part I's, Part I.2's, Part X.5's and the province's;
  here because a plan's `opening` holds them and `planning.person` may not depend on `personal.tax`) and
  `ProvincialInstalmentBase` (the province's base from its tax on the return, so each province's own statute stays on
  its own type), `Json`, the `Clock` (`CommonBeanConfig`); `common.id` (strong ids), `common.affiliation`
  (`AffiliatedPersons`: s. 251.1 over spouses and who controls which corporation, which `capital` and
  `corporate.association` each give it), `common.reference` (`ReferenceData`, `ByYear`, `IndexedByYear`,
  `PublishedTable`, `TablesUsed`, `Engine`, `Calculator`: what every calculator is, the tables a year reads, and
  `PublishedYears`), `CarryBack` (where a year's loss goes back to), `LossesCarriedBack` (what a loss carries back to a
  year, by its `Type`) and `CarryBackFilings` (one run's filings of the preceding years it goes back to, and the years a
  carry-back reworks, what each passes on to the next and what of it reaches a year, the loss year's too), a person's (a
  person's taxation years are calendar years; a corporation's, two of which may end in one calendar year, are
  `corporate.tax.PrecedingFilings`', which shares its `passedOn` and `reaching`), `Election`, `Policy`, `Elected` and
  `OptimizingCalculator` (a calculator's elections, chosen by a policy over its pure calculator: `corporate.tax`),
  `common.solver` (`Root`, `Threshold`: the least whole unit where a one-way test holds or the greatest (`least`,
  `leastGivenHigh`, `greatest`), and `Threshold.Bracket`, the greatest searched a step at a time by its caller, doubling
  or galloping from a hint then halving, `Optimum` (Piyavskii–Shubert over whole units; `highestToothed` for a function
  with teeth, its jumps counted from a one-way tooth; `lowestLevelled` for a least that may be a plateau: the caller
  reports at each cent a level, figures the function reads its argument through alone, compared in order and moving one
  way as a list (each later figure the same way as the list wherever the ones before it hold still), so an interval
  whose ends share a level is the ends' value throughout, exactly, and closes whole, which no slope bound can prove of a
  plateau at the best; jumps of any size where the tooth steps, bounded by a floor the function never goes below; the
  answer the plateau's first cent; and a unit's floor onward, a bound from it up the caller knows once it's evaluated;
  `lowestBounded` for an expensive function under a cheap bound of its shape, with a floor onward the caller proves
  higher on demand: an anchor kept unless a cent is proved below it by more than a margin, the expensive function asked
  only where the bound leaves a cent possibly below; then the least to the cent), `LeastUpTo` (a function's proved least
  up to any cent from a search's evaluations), `NeverBelow` (a proof that a function is never below a level over a
  range, its parts split at power-of-two cents and kept, so the next range's proof takes them, and the least it proved
  over a range; once two values are seen further apart than its shape allows, it proves nothing more), `Unimodal`: the
  window about the best of points that rise and fall once (a Fibonacci search), `FixedPoint`, `Convex` (the least over
  whole units of a function convex up to a declared noise, where a slope bound can't close a flat range: a gap bounded
  by the lines through the two points filed either side, extended across, under a ceiling where the caller has one, a
  value reached elsewhere that a range proved no lower than is left at; and a level's left edge with its outer point,
  every unit left of which convexity puts above the level), `Choice`: the best of a short list; each of `Root`,
  `Threshold`'s searches, `Optimum`, `FixedPoint` and `Convex` returns `Solved`/`Convergence`: the steps it took of its
  limit and how far from settled it stopped; `Solver` names each and builds its NOT_SETTLED warning),
  `common.validation`, `common.tool` (`CalculatorTool`: a calculator as the MCP server offers it), `common.form`
  (`Form`, `@FormLine`, `@OnForm`, `@Statute` and `Act`, `@Planner`, `@Given`, and `FormAmounts`, which lists a result's
  amounts by form and line).

`Province.DEFAULT` is a default at a request's edge, accepted as one: where a calculator's request that names no
province, or a plan's person or corporation it places nowhere (no residence, no spouse's, no holder's), is taken to be.
There is one, named, and the API gives it (`defaultProvince` in each calculator's `GET …/years` and in
`GET /api/v1/projections/provinces`), so a page shows it without writing one in; past the request's defaults, the engine
reads only the province each owner was given. Making the province required instead was weighed and not taken.

### Tables a result read

Each calculator's result carries the tables it read (docs/code.md, Reference data), and each endpoint reports the sum in
its `engine` block. In a projection a flow whose amount came from a table carries it (`MoneyFlow.tables`, set where the
amount is worked out); a check that decides something without booking it (a benefit worked out to nothing, a threshold
not met, a default filled in) records what it read where it happens (the year's `booked.read`, `IncomeYear.checked`,
`CorporateYear.checked`, the normalizer's defaults); and the projection sums them with each year's tax and room. A
calculation with nothing to work on (CPP on no pay) decides nothing and isn't counted.

## The plan's shared packages

- `planning.common`: the plan's own types: `Market` (sealed: a run's prices, wages, investment growth and cash interest;
  `ConstantMarket` from the assumptions, `PathMarket` a year's own inflation and excess return), `Assumptions`,
  `NominalAndReal`, `PlanAmount`, `AmountRule`, `Growth`, `Normalized`, `Totals`, `AccountType`, `RoundChange` (what a
  round of running the plan changed for the next: the payment rounds' and the trusts'), `CarryBackLedger` (either
  owner's losses carried back: where each loss year's went, what each earlier year has carried in, the refunds committed
  and repaid; which carries a cut takes back stays each side's).
- `planning.person`: `Person` (sealed: `Taxpayer`, `Dependant`), `Relationship` (sealed: `UnionRelationship`,
  `ParentRelationship`), `CppPension` (sealed: `EstimateCppPension`, `EarningsCppPension`), `Timeline` and `Markets` (a
  run's market from the assumptions and the timeline: beside the `Timeline` it reads, since `planning.common` is read by
  this package), `ResidenceInCanada` (when a person resides in Canada, as each reader's provision draws it; `Residence`
  is their province's).
- `planning.event`: `LifeEvent` (sealed, dated) and `LifeEvents`, the plan's calendar: who is alive, married, retired,
  converted, closed, and when.
- `planning.flow`: what every flow says about itself, for either owner: `MoneyFlow` (the contract `HouseholdFlow` and
  `CorporateFlow` extend), `FlowOrigin` (scheduled, mandatory, strategy, tax), `TaxCharacter`, `TaxableAmounts`,
  `GainSource` (what realized a gain, and the origin it gives one no sale realized: a sale's gain takes the sale's).
  Each side's flows are its own records (Types that look alike).
- `planning.account`: `Account` (sealed, one class per `_type`) and every kind of it: `CashAccount` (`ChequingAccount`,
  `SavingsAccount`), `InvestmentAccount` (every kind that holds investments: `NonRegisteredAccount`, `TfsaAccount`,
  `FhsaAccount`, `RespAccount`, `RrspAccount` and its `GroupRrspAccount`, `SpousalRrspAccount`, `LockedInAccount` with
  `LiraAccount` and `LifAccount`), the corporation's `ShareholderLoanAccount` and `DueFromShareholderAccount`,
  `AccountKinds` (one of each, for what the kinds answer), `AccountStage` (entered, converting or converted in a year:
  set on the household's ledger as the year opens, and what the kinds answer their withdrawal character, reported type
  and locked withdrawals from), and `ContributionRoom` (sealed: the TFSA or RRSP room a deposit uses, and whose),
  `AccountLedger`, an account's money through a projection, `CashInterest`, what cash earns between the dates money
  moves, and `AccountYear`, the row each account's year is reported as, for a person or a corporation.
- `planning.investment`: `Holdings` (what an investment account holds: a `SummaryHoldings`, the account as one holding,
  or `ListedHoldings`), `Investment` (a holding) and `Portfolio` (growth, distributions, sales and purchases, gains
  realized on purpose; `averageIdentical`, s. 47(1)'s pooling over an owner's `PooledHoldings`), for people's
  non-registered accounts and corporations alike; `AccountEarnings` (what a year's accounts earned and realized, kept by
  both owners' booked flows); `PortfolioSummarizer`; `PropertyTrades` (an owner's trades of each property, through the
  same snapshots for people and corporations, asking the capital property calculator for the superficial and suspended
  losses) and `TradeRecord` (every owner's, published a year at a time, a loss matched against them all by an
  `Affiliation`); `CapitalPropertyRequests` (the capital property calculator's request of them, in dollars: the plan has
  no units); `YearEndTrades` (December 31's rebalancing, gains on purpose and loss harvesting, each side booking them
  and saying whose gains a loss offsets).
- `planning.trust`: the plan's trusts (`Trust`, its `TrustAllocation`s, contributions and `Rollout`) and what they pay:
  `TrustReceipt` (a dividend a trust received, by payer, day and type), `TrustPayout` (what it pays a beneficiary of
  one, a person or a plan corporation, `Kind.TO_CORPORATION`), `TrustSlip`: the model alone, the engine being
  `planning.projection.trust`'s. Its T3 decides the payouts once (`planning.projection.trust.TrustPayouts.decided`);
  each side asks through a handle of its own, the household through `TrustPaying` and the corporations through
  `TrustPayoutsToCorporations` (`paid`: what the trusts pay the plan's corporations of a year's receipts; `paidThrough`:
  of the household's draws through a day; `reachedFrom`: the corporations a payer's dividends reach through trusts),
  both implemented by `RoundTrustPaying` on the round's attributions and TOSI facts (`NONE` for a plan without a
  corporate beneficiary), since `planning.corporation` can't read `planning.projection`.
- `planning.budget`: expenses and transfers (`BudgetItem`), `BudgetProjector` (dated payments), `BudgetSummarizer`
  (`DefaultBudgetSummarizer`, `POST /api/v1/budget/summary`).
- `planning.business`: a business, whoever carries it on (a corporation or a sole proprietorship): its `BusinessIncome`
  (the yearly income before the running costs and expenses the plan lists), its `Hst` (the HST it charges, its sales
  their own figure), `RunningCost`s and `BeforeStart` (its books' figures for its owner's year that includes the start,
  before the start), one meaning for both owners, each owner's default said beside it and filled by its own normalizer;
  `BusinessAccruals`, what a business earns and costs by date for any owner (a `BusinessOwner`, which both a
  `Corporation` and a `Business` implement), each side wrapping its months in its own flows; `BusinessHstRequests` (a
  fiscal year's HST request, its months, quarters, and associate-supply helpers) and `HstMethod` (what the regular and
  quick methods keep, plus `AssociateSupply`), with cross-entity ETA s. 127 associates coordinated in
  `planning.projection.HstAssociates`.
- `planning.property`: `Property`, `PropertyProjector`.
- `planning.debt`: a household's and a corporation's debts (`Debt`, `CorporateDebt`, sharing their balance, rate,
  schedule and security in `DebtTerms`: lines of credit, HELOCs, loans), `DebtProjector` (scheduled payments, year-end
  balances, a property's encumbrance at a death).
- `planning.insurance`: `LifeInsurancePolicy` (`TermPolicy`, `PermanentPolicy`: `WholeLifePolicy`,
  `UniversalLifePolicy`), `LifeInsuranceProjector`.
- `planning.funding`: how an owner's payments are funded on their date, the same for every owner (and
  `DividendCapacity`, what a corporation can pay a household's funding, by tranche): `FundingChain` (the paying source,
  the cash-flow account, the `FundingPolicy` over the other sources, minimum balances last, the shortfall; a `day` of
  payments draws from the policy once for what they all still need) over `FundingSource`s. Every source answers the same
  `Offer` for a date (open or not, the most it can give, what a policy may take, its minimum and what the plan schedules
  by December 31, what's blocked, its taxable owner, its `Withholding`, a registered account's the RRSP calculator's
  `WithholdingSchedule`); the policies read the offers and the `FundingContext` (committed income), and only the
  source's own withdrawal books anything. December 31 pays each RRIF's and LIF's offered minimum and scheduled.
- `planning.stress`: the stress cases as data (`StressCase`, sealed: `PresetCase`, a `StressPreset` by name;
  `MarketCase`, a path in stretches from the start, the retirement or a date or an event the calendar dates
  (`PathStart`, `Timeline.calendar`); `HistoricalCase`; `LongerLifeCase`; `EarlyDeathCase`; `TaxRulesCase`, changes to
  the tax law, each a sealed `TaxRuleChange` kind), shared so a plan can hold its own. Each case makes its runs
  (`StressCase.runs`, each `Run` its `Markets`, the lives it moves and the law it changes) from a `StressCase.Context`
  (the plan's taxpayers and start, the presets, the market's `History`) that `planning.simulation` implements; it
  projects them.

## `payroll`

A calculator both sides share: `PayrollDeductionCalculator` (a year's CPP and EI), `PayPeriodCalculator` (one pay's CPP,
EI and income tax), `IncomeTaxWithholding` (the income tax on a pay, from personal tax: the federal part by the Income
Tax Regulations' ss. 102, 103 and 106 and Schedule I, the province's by T4127's steps), `ContributoryPeriod` (the CPP
Act's contributory months, ss. 12, 17, 19: the CPP's rule, kept here with the contribution tables that give its ages, as
`payroll` is shared and can't use the CPP calculator's package; payroll works it out from the facts a request gives),
`PayrollCalculator` (an employer's year of payroll, its employees and each one's pays, its remitting facts and its
payroll tax's; each pay's deductions, each employee's T4 and their return on it, the T4 Summary, the PD7A remittances,
dated, and the province's `PayrollTax` on its return's lines, from the `ByProvince` registry of `ProvincialPayrollTax`:
`OntarioEmployerHealthTax` today, which also says when it's paid) and `EmployerPayroll` (the `RemitterType` and when a
remittance is due, the calculator's). The household's pays ask the entry point, one request an employer and year with
each of its employees (`planning.household.income.PayrollRequests`, the plan's prices and wages on it), so
`PayPeriodCalculator` is its internal (`ArchitectureRulesTest`); so do the corporations' remittances and payroll tax
(`planning.corporation.projector.CorporatePayrolls`: each plan corporation's year, its employees' pays with what it pays
apart from them, its group's remittances of the two years before and its share of the group's Employer Health Tax
exemption, each grouped member's remuneration and exemption alone asked of the entry point too). Each remittance and the
payroll tax carry the tables they read, which the projection books them with. `PayrollDeductionCalculator` stays public:
the household's return claims the year's CPP and EI across all of a person's employers (Schedule 8, T2204), which no one
employer's response holds, so the projection gives it each employer's T4 figures (boxes 26, 24, 16, 16A and 18, of the
pays from the start in the start year) and the person's facts (`onReturn` with a `Contributor`), and it works out the
months and the lines.

## `capital`

A calculator both sides share, as `payroll` is: `CapitalPropertyCalculator` (a household's people's and corporations'
trades of their securities, in their own and their registered plans' accounts, with each year's spouses and
shareholdings; each person's superficial losses and the cost they add, each corporation's suspended losses and when each
is realized, each owner's year on T1 Schedule 3 or T2 Schedule 6). Inside: who held what after each trade
(`HeldProperty`), affiliated persons (`YearlyAffiliations`: each year's spouses and shareholdings given to
`common.affiliation.AffiliatedPersons`, s. 251.1), substituted property (`SubstitutedProperty`) and the suspended
losses' realizing (`SuspendedLosses`). The projection asks it through `planning.investment.PropertyTrades`, a request
for each owner's year with the trades of the years either side.

## `hst`

A calculator both sides share, as `payroll` is: `HstCalculator` (the regular, quick and simplified methods, reporting
periods and instalments), `SalesTaxNames` (each province's sales tax by its name, for the pages). Inside, a class per
method: the quick method's election resolved once for the year (`QuickElection.window`, a `QuickElectionWindow`: the
fiscal months it covers and why it ends, s. 16(2), and its threshold amount, `QuickThresholdAmounts`), then
`RegularMethod`, `QuickMethod` (on the window, the part-year by `FiscalMonths`) and `SimplifiedMethod`, and
`HstReporting` (the periods, `ReportingPeriods`, the annual period and its instalments).

## `realty`

A calculator area both sides share, as `payroll`, `capital` and `hst` are: `RealPropertyDispositions` holds the shared
real-property disposition rules (s. 40(2)(b) principal residence exemption, s. 46(1) personal-use floor, s. 45(1)(b) and
s. 13(7)(c) partial income-use split, and depreciable class recapture, terminal loss and s. 13(21.1) building/land
reallocation), used by `estate`'s `PropertyAtDeathCalculator` and by `RealPropertyCalculator`
(`DefaultRealPropertyCalculator`
+ `ElectingRealPropertyCalculator`); `LandTransferTaxCalculator` works out provincial land transfer tax and first-time
  homebuyer refunds through `ByProvince<ProvincialLandTransferTax>` (Ontario's `OntarioLandTransferTax`).

## `personal`

The person's calculators.

- `personal.tax`: `PersonalTaxEngine` (federal + the taxpayer's province's `ProvincialTax`, from the `ByProvince`
  registry: `OntarioTax` today, each on its own `TaxTables`: the core every jurisdiction shares, with `Federal`'s rules
  or the province's programmes, a province's in its own file beside its tax (`OntarioTaxTables`); federal tax and the
  province's walk the same steps, `JurisdictionTax`, each with its own rules between them; the province's part of a
  graduated rate estate's tax and of withholding's T4127 steps are two smaller strategies of its own,
  `ProvincialTrustTax` and `ProvincialWithholding`), `PersonalTaxRules`, `PersonalTaxCalculator` and the marginal-rates
  endpoint. Inside the engine, a class per form: a return is `T1Return` (`T1NetIncome`, `T1TaxableIncome`, `T1206`,
  `Schedule1` with `Schedule9`, `T691`, then the province's: `OntarioTax` with `OntarioTaxReduction`,
  `OntarioLiftCredit`, `OntarioHealthPremium`), an estate's `T3Return` (line 28's designation `T3Line28`, the payouts
  its income reaches `PayoutWithinIncome`); above them the household's choices, on `YearReturns`, the year's returns
  worked out once. `DefaultPersonalTaxEngine` files the year. What it has where a year leaves an election out is the
  `Choosing` interface it is built with (the pure engine's refuses, its choosing copy has the electing engine's rules).
  The rest of its work is package-private parts: `SplitPensionReturns` (the pension split, `T1032`, and the returns with
  it) and `RightsOrThingsReturns` (s. 70(2)'s separate returns and what s. 118.93 shares with the final return), built
  once per engine, its choosing copy's its own; with them `SeparateReturnLimits` (the separate return's claims as given,
  refused past its entitlement as the engine files it), one per engine too, and the static `SeparateReturnEntitlements`
  (what the separate return may claim). The three ask the engine back through `SplitPensionReturns.Work` (the year's
  returns) and `RightsOrThingsReturns.Work`, which extends it (a return, a filing), both one private object of the
  engine's. What the returns carry forward is `CarryForwards`, over the tables alone, one the pure engine and its copy
  share. The claims are `HouseholdClaims`' (with `Schedule2`), who may claim each dependant's amounts at all
  `DependantClaimants`' static rules; the years a loss or a final return's gifts go back to are `PrecedingYears`', what
  a reworked year carries on `CarriedOn`. The credit amounts every jurisdiction's return lists (`CreditAmounts`, its
  lines one list, `CreditAmounts.Line`, that the sums and each jurisdiction's groups read) are worked out by `Schedule1`
  on the jurisdiction's tables, the gifts' credit by `Schedule9`; each jurisdiction's tuition amount and spouse's
  transfer by its `TuitionAndTransfers` (`FederalTuitionAndTransfers`, a province's beside its tax:
  `OntarioTuitionAndTransfers`), which `JurisdictionTax` and `Schedule2` read. The calculator is two classes, as
  corporate tax's. `DefaultPersonalTaxCalculator` is pure: it files an `Elected<PersonalTaxRequest>` (every election the
  law leaves to the taxpayer or the legal representative given as its form line: the claims and their claimants, the
  pension split, the s. 20(12) deduction, the foreign tax credit, the losses and gifts claimed, a separate return of
  rights or things and its claims, the T1A lines of a loss carried back) and chooses nothing, refusing an election left
  out. Before it files, it refuses what the request gives past the law: who claims (`ClaimRefusals`) and the amounts
  past their limits (`LimitRefusals`), the rest of the request's reading its own; the marginal rates are
  `MarginalRateScan`'s, which refuses nothing and keeps the scanned bands. Inside the engine a claim of an amount (lines
  25300, 25200, 40427, 40500, Schedule 9 line 34000; a T3's gifts, Schedule 12 line 98 and Schedule 11 line 11180) is a
  `Claim`, given or left out, read once from the request's nullable field where the return's income is built; one left
  out is chosen where the return reads its room, by the return's rules (`ReturnRules`), and refused there without them,
  only where there is something to claim. `ElectingPersonalTaxCalculator`, the bean every caller gets, chooses each
  election the request leaves out by the `PersonalTaxPolicy` it names (`ElectingPersonalTaxEngine`), writes every chosen
  election into the request and files that written request on the pure path (not again where nothing was chosen), so a
  caller's figures are always those of a complete request a caller could send: the model's, and
  `calculate(optimized(r).request())`'s (`OptimizedRoundTripTest`). `optimized` returns the written request with its
  response, `elections[]` is read from it, `calculate(Elected)` files one, and `PersonalTaxElections` is a household's
  elections apart from its facts (`of`, `applyTo`), as `CorporateTaxElections` is a corporation's. The second filing is
  the design's cost (docs/performance.md, Where the engine stands).
- `personal.tax`'s refusals gather: every field refused, across every return, in one response, the set defined once for
  the engine and the model (R0 ∪ R1, docs/testing.md, Reference models), R1 filing the request again with each field R0
  names read as not given. So each refused field is a `RefusedField` (a person's, a dependant's or a preceding year's,
  and which field), made where the refusal is made, its path and its not-given reading from the one value: a refusal
  without a reading can't be written, where reading the paths back had found one only at run time, on refused requests.
  Inside the calculator they travel in a `RefusedRequest`, an `InvalidRequestException` at its entry points.
- A person's, a trust's and a corporation's net capital losses are a balance a loss year (the request's, a plan's
  opening and the response's `netCapitalLosses`), each at its loss year's inclusion rate, as CRA keeps them (T4037 ch.
  5), a claim converting each at the claim year's rate (s. 111(1.1)(a)), oldest first: one pool at the law's rate loses
  a cent under a rate change and can't be exact for years at different rates. A corporation uses
  `common.NetCapitalLossBalances<LocalDate>`, keyed by its taxation year's last day (two may end in one calendar year:
  `corporate.tax.TaxationYears`), summing each balance's `A × B/C` unrounded via
  `NetCapitalLossBalances.InclusionRates<K>`. A person and a trust use `common.NetCapitalLosses<K>` (wrapping
  `NetCapitalLossBalances<K>` with their s. 111(1.1)(b) and (2)(b) claims, delegating unrounded `atTheYearsRate` and
  `apply` to the pool and rounding the pool total once at the cent), keyed by calendar year for a person and
  taxation-year end for a trust or estate (two may end in one calendar year: `common.TrustTaxationYears`).
- `personal.benefit.cpp`: `CppCalculator` (from a `CppPensionSource`, sealed: `CppEarningsRecord`,
  `CppServiceCanadaEstimate`), `CppRules` (beside the pension: the survivor limit, the rounding), `CppInputs` (statement
  parsing, future earnings).
- `personal.benefit.oas`: `OasCalculator`, `OasRules` (its constants), `GisCalculator` (and the Allowance), the
  recipient's province's `ProvincialGisSupplement` (the top-up to the GIS, picked by the projection: `OntarioGains`).
- `personal.benefit.payment`: `BenefitPaymentDates` (the federal benefits' payment dates, which the OAS, child and
  credit benefits and the projection read) and `PaymentCalendar` (one benefit's published dates, a province's own
  benefit's too: the Ontario trillium benefit's, which `OntarioSalesTaxCredit` takes).
- `personal.benefit.child`: `ChildBenefitCalculator` (a benefit year's months, the Canada and child disability benefits,
  and the family's province's `ProvincialChildBenefit`: `OntarioChildBenefit`), `ChildBenefitRules` (the rule it counts
  a child by, a qualified dependant's months, which the CPP's family allowance months are read from). The projection
  asks it for each recipient's benefit year (`planning.household.projector.ChildBenefitRequests`, the mapping the page
  fills from too: each child's months with the parent paid, the family's income from the month a change of status
  applies), and pays the months of the calendar year.
- `personal.benefit.credit`: `SalesTaxCreditCalculator` (the Canada Groceries and Essentials Benefit, and the
  recipient's province's `ProvincialSalesTaxCredit` with its payment schedule: `OntarioSalesTaxCredit`; its one entry
  point, `calculate`, answers each month of the benefit year asked: both credits' amounts, what is paid and when, and
  which of a couple the province's goes to; `SalesTaxCreditRequests`, in `planning.household.projector`, builds its
  request from the plan for the page and the projection).
- `personal.registered`: `TfsaCalculator`, `FhsaCalculator`, `RespCalculator`, `RrspCalculator`,
  `WithdrawalLimitsCalculator` (RRIF/LIF minimums and maximums, from `RrifMinimumRules` and `LifMaximumRules`), and
  `LockedInRules` (earliest LIF age, unlocking, and small balances across locked-in jurisdictions; the plan asks the
  calculator through `planning.household.account.LockedInRequests`).
- `personal.tosi`: `TosiCalculator` (a specified individual's year of dividends from private corporations, each an
  excluded amount or not by s. 120.4(1)'s exclusions and (1.1), and the split income T1206 taxes;
  `DefaultTosiCalculator` reads as the law's steps: whole exclusions, then each person's returns on what is still split
  income), reading `personal.shareholder.PrescribedRates` for the safe harbour. The projection asks it through
  `planning.shareholder.DefaultTosi` (the years each person is free of TOSI), the personal tax taxing the split income
  it gives.
- `personal.attribution`: `SpousalAttributionCalculator` (spousal and minor income/gain attribution under ITA ss.
  74.1–74.5) and `CorporateAttributionCalculator` (the s. 74.4 corporate attribution rule on transfers or loans to a
  corporation).
- `personal.shareholder`: `ShareholderDebtCalculator` (ITA s. 15(2) shareholder loan inclusions, s. 80.4(2) deemed
  interest benefits, and s. 20(1)(j) repayment deductions) and `PrescribedRates` (quarterly Reg. 4301(c) prescribed
  interest rates).

## `corporate`

The corporation's calculators.

- `corporate.tax`: `CorporateTaxCalculator` (federal + the corporation's province's `ProvincialCorporateTax` from the
  `ByProvince` registry, `OntarioCorporateTax` today on its own tables, `CorporateTaxTables.Provincial`, its tax
  `OntarioSchedule500`; refundable taxes, dividend refunds, notional accounts) for one year of one or more corporations
  (`CorporateTaxYear`; its larger parts each a class of its own: `Opening`, the last return's, `Claims`, `CarryBack`,
  `BalanceSheet`, `OutsideAssociates`, `NextYear`, `AsAssessed`, a wind-up's `Subsidiary`), and `PassiveIncomePlanner`,
  a planner on it that works none of the law (each level next year's return through `calculate`, the adjusted aggregate
  investment income this year's Schedule 7). Inside, a class per form: each associated group's members and what the
  request gives of it, its outside associates, agreement and last year's grinds, worked out once (`AssociatedMembers`);
  the business limits shared in each (`BusinessLimits`), then each corporation's return, `T2Return` (`T2Schedule6`,
  `T2Schedule3` with Part IV, `T2Schedule1`, `T2TaxableIncome` with `T2Schedule4` and `T2Schedule2`, `T2Schedule7`,
  `T2PartI`, the province's, `RefundableDividendTaxOnHand`, `DividendRefund`, `T2Schedule53` with Part III.1,
  `T2Schedule89` with Part III), payers before their connected recipients; then the group's totals (`AssociatedGroup`),
  the payments (`CorporateInstalments`), and a wind-up's payout run to agreement (`WindingUp`). `CorporateTaxRules`
  beside it holds the law's figures the projection needs before a year's facts are known or with no corporation's year
  to ask (the dividend refund rate, a group's business limit for its income and capital, a year's instalments from last
  year's return, the CDA at a time in the year), each from the same tables and steps the calculator uses. The calculator
  is two classes. `DefaultCorporateTaxCalculator` is pure: it takes an `Elected<CorporateTaxRequest>` (every election
  the law leaves to the corporation given, as a field named after its form line: the claims, line 407 and 632, the
  bump's designation, the wind-up's payout, capital dividend, eligible designation and s. 184(3), Schedule 23's
  agreement, the instalment option) and chooses nothing, so a figure is the law's alone and the model can be compared on
  it exactly; one it can't work without an election it refuses. `ElectingCorporateTaxCalculator`, the bean every caller
  gets (the endpoint, the tool, the planner, shares at death, the projection), is an `OptimizingCalculator` over it:
  each election a request leaves out is chosen by the `CorporateTaxPolicy` the request names, nested innermost first
  because each reads the year the inner ones settle, named in `CorporateTax.elections[]`, and the complete request filed
  by one pure call; a request giving every election is one. Its `optimized` returns that complete request with the
  response, `calculate(Elected)` files one on the pure path (refusing what's missing or refused of the elections), and
  `CorporateTaxElections` is a corporation's elections alone (read from a complete year, set on one, refused by the same
  checks as its validators'): shares at death passes each wind-up's in so (docs/model/shares-at-death.md). The two are
  split so that the search lives in one place, on `common.solver`'s searches and tested for optimality on the engine
  alone, and what the law fixes is tested against the model without a policy in it (docs/model/corporate-tax.md,
  Conventions). `WindUpGroups` is the wind-up mechanics both the plan and shares at death use, so the rule has one
  implementation: corporations wound up together, each subsidiary's payout worked first and its parent's part of it (the
  parent's `payoutShare`) given to the parent's wind-up, each s. 88(1) subsidiary's route (its property distributed or
  paid out before) given or the one paying the parent's holders more, each group one request to the calculator with its
  loss carried back. It works over `CorporateTaxYear` (a corporation's subsidiaries its `windUp.subsidiaries[]`, its
  holders its wind-up's shares) so that `corporate.tax` needs nothing of the plan, which `planning.shareholder`'s
  `ShareValues` builds the route-free years from.
- `corporate.tax` stays one flat package, settled by trying each cluster. A sub-package is the vertical's own
  (`ArchitectureRulesTest`), so the request, the response and their parts, which `planning`, `estate` and the app use,
  stay in it; and the calculation's clusters read the package's internals both ways (`CorporateTaxTables`,
  `ProvincialCorporateTax`, `Opening`, the `T2Schedule*` forms and their accessors), so each would make types and
  members public, at least: the instalments ten, the associated group's types fourteen, the winding-up seventeen, the
  dividends and Part IV nineteen, the loss carry-back six for two files. What `PersonalTax` has, each part in a file of
  its own, `CorporateTax`, `CorporateTaxYear` and `WindingUp`'s package-visible records now have too; the size of
  `WindingUp` is one calculation, split when its steps need it.
- `corporate.association`: `AssociationCalculator` (a taxation year's related and associated corporations from who holds
  their shares, s. 251 and 256, each corporation's T2 Schedule 9 and the associated groups), each period's `Shares`
  (ownership by votes and value through holding corporations), `RelatedPersons` (s. 251), `AssociatedAtATime` (s.
  256(1), (1.3), (2)) (its holdings are `common.affiliation.Shareholdings`, which s. 251.1's control reads too). It
  reads no tables.

## `estate`

What's about a death, from the personal and corporate calculators: `ProbateCalculator` (the deceased's province's
`ProvincialProbate`, Ontario's `OntarioEstateAdministrationTax`, on the primary will's estate, and what one will would
have cost), `EstateIncomeTaxCalculator` (a graduated rate estate's T3, from
`personal.tax.PersonalTaxEngine.graduatedRateEstate`, which owns the rate tables), `SharesAtDeathCalculator` (the double
tax, the loss carry-back and the 50% solution, from the personal tax calculator's final return, the corporate tax
calculator's wind-up and the estate's tax; its pure calculator files each wind-up on corporate tax's pure path with the
request's `windUpElections` and each final return on personal tax's with its `finalReturnElections`, and its electing
calculator chooses what's left out in steps innermost first: the final returns' and the wind-ups' elections (through
personal's and corporate's `optimized`, called on purpose, so a search inside a search shows in the code and the
counts), T2054 line 100, the ways and each subsidiary's s. 88(1) route, every combination of the routes left out;
`DefaultSharesAtDeathCalculator.Run` is one request's steps, each part of its work a package-private class: over the
run's `RunContext`, `WindUpFiler` (the wind-ups filed), `FinalReturnsFiler` and `EstateReturns` (the final returns and
the estates' T3s), `ValueAtDeath` and `PayoutParts` (the holdings' values and parts of the payouts), `Pipeline`,
`CapitalDividendsChosen` and `LossCarriedBackChosen` (the pipelines, the line 100 and the loss carried back, each with
the searcher the electing calculator gives, none on the pure path; the loss carried back's also the least final returns'
tax, proved, that bounds the line 100 search's heirs, and the proof that the whole excess stands); the static
`PayoutSplit` (a wind-up shared among its holders) and `RefundKeptSettling` (the refund kept); and `DeceasedDraft` (a
deceased's ways out), over its `Work` alone. A part that needs the run's holdings each way asks through its own small
`Work` interface (`WindUpFiler.Pipelines` for the wind-ups), which `Run` implements; it is a standalone calculator in
`estate` with its own endpoint (`POST /api/v1/estate/shares-at-death`) and MCP tool (`estate-shares-at-death`), verified
under permanent JaCoCo branch coverage and PIT mutation gates (`coverage-verified.txt`)), `PropertyAtDeathCalculator`
(each property's deemed disposition or rollover, a residence's exemption, an RRSP's or RRIF's value as the deceased's or
the spouse's income: `PropertyAtDeath`'s dispositions and the two returns' lines; `PassesAsTheLawAllows` checks who each
can pass to; it reads only the personal tax rules' inclusion rate).

## `accounting`

What happened in a corporation's books and returns, independent of `planning` (using only `common` and `corporate`),
each vertical exposing a `Calculator`, normalizer, REST controller, and `CalculatorTool`:

- `accounting.reconcile`: `ReconcileCalculator` (`DefaultReconcileCalculator`, `POST /api/v1/accounting/reconcile`),
  runs `CorporateTaxCalculator` on a standalone `CorporateTaxRequest`, compares sixteen T2, Schedule 4, Schedule 53, and
  Schedule 89 lines against optional `FiledReturn` figures (`filed - calculated`), and returns each corporation's
  `nextOpening` carry-forwards.
- `accounting.compliance`: `ComplianceCalculator` (`DefaultComplianceCalculator`, `POST /api/v1/accounting/compliance`),
  evaluates statutory tax filings (`T2_RETURN`, `T2_SCHEDULE_50`, `T2_SCHEDULE_9`, `T1135`, `T5_SLIPS_AND_SUMMARY`,
  `T2054`, `T2057`) and minute-book entries (federal s. 89(14) and ITR s. 2101 records plus
  `ByProvince<ProvincialCompliance>`, Ontario's `OntarioCompliance`) with holiday-adjusted `DueDay` dates via
  `TimeLimits`.
- `accounting.gifi`: `GifiCalculator` (`DefaultGifiCalculator`, `POST /api/v1/accounting/gifi`), aggregates cent-exact
  corporate book balances by 4-digit GIFI code, rounds half-up to whole dollars into T2 Schedules 100 and 125, absorbs
  balance-sheet rounding differences into `roundingLine` (default `3600`), and optionally reconciles net income (`9999`)
  against `schedule1LineA`.

## `planning.household`

The household's side of the plan.

- `planning.household.business`: `Business` (a taxpayer's sole proprietorship, implementing `BusinessOwner`),
  `BusinessNormalizer`, `ValidBusiness`, and `BusinessYears` (deterministic pre-run T2125 schedule via
  `PersonalTaxRules.t2125`, monthly cash accruals, work-space-in-home line 7O carry-forwards, and cessations).
- `planning.household.income`: `Income` (sealed by `type`: salary, dividend, other), `IncomeProjector` (dated pays with
  deductions at source, CPP and OAS pensions through `GovernmentPensionSchedule`).
- `planning.household.loan`: `SpousalLoan` and `SpousalLoanYear` (direct prescribed-rate spousal loans under ITA s.
  74.5(2)).
- `planning.household.account`: the personal accounts' normalizer and validation (`OwnedByPerson`), and
  `AccountConversions` (when each converts).
- `planning.household.projector`: `AccountProjector`, which runs the household's year:
  - The projector's simulation walks the year's dates over `HouseholdBooks`, the year's books: the ledgers
    (`HouseholdLedger` per account, `PersonLedger` per person, carried in `HouseholdState`) and how money moves between
    them, through `YearBooks`, in the year's `YearContext`. The moves themselves are `AccountMoves` (each booked, with
    what it did to the properties and the funders; `IdenticalProperties` averages cost bases before a sale, s. 47),
    built before the sources that use it, so nothing gets the books before they're built. Accounts grow between dates
    through `HouseholdGrowth`, on the shared `planning.account.AccountGrowth`, as a corporation's do.
  - What the year booked is `BookedFlows`: the flows (`HouseholdFlow`, sealed: `Scheduled`, the ones a year walks by
    date, and `Booked`, the ones only its steps book) in the order applied, each with its tax character, its origin
    (scheduled, required by the rules, the strategy's, the tax system's) and, for money moved, its
    `HouseholdFlow.Reason`. The year's tax, contribution room, RRIF and LIF limits and its report read it, never the
    plan model; its spending and life insurance read the household's and the corporations' together.
  - The year's steps: two ordered lists of `YearStep`s (January 1: `LockedInUnlocking`, then `RetirementWithdrawals`
    opening; December 31, in the law's order: `PortfolioYearEnd`, `RetirementWithdrawals` closing, the TFSA excess tax,
    `DeathsAtYearEnd` (estates, probate, `DeathRollovers`, `AccountsAtDeath`, both asking the property at death
    calculator through `DeathDispositions`, which `projection.PropertyAtDeathDispositions` implements), `TaxAtYearEnd`
    (deductions, `IncomeFills`, the RRSP excess tax, `TaxSettlement`, the year's incomes recorded), the ledgers closed,
    the report, and the deceased's accounts passed on). A step with results hands them to the year's
    `AccountsYearReport` through the books.
  - Funding a payment: `PaymentFunding`, the shared `FundingChain` over the year's `HouseholdSource`s (`AccountSource`,
    `DividendSource`; `YearSources`), with what only people have (TFSA room, closed registered accounts, income
    ceilings).
  - Tax and income: `HouseholdIncome`, `YearEndTax`, `AccountIncome`, `WithholdingTax`, `TaxPaymentSchedule`, and the
    `BenefitSchedule`s (GIS, child benefits, sales tax credits). What a later year pays on a year's returns it reads
    from `BaseYearIncomes`, the one lookup of a base year's income (carried in `HouseholdState`): each person's return
    as filed at its year's end and as each rework since assessed it, read as known when the payment is made
    (`asKnownBy`), by a benefit year's base taxation year (`BenefitYear`) or a calendar year; the workers benefit's
    advances read the preceding year from it, the RESP's income-tested grants the household's kept returns. No schedule
    works out a base year of its own (`year - 1`), and it holds no year before the plan. The GIS's, by job:
    `GisSchedule` pays each month; `GisApplicants` builds a person's request from the plan's facts; `GisStatements`
    chooses the statements of estimated income a half files (its `Weighing`, the `GisFiling` chosen, the `GisArrears` a
    late one pays back), `ProvincialGisStatements` the province's own, filled on what they pay, with `GisExpected` (what
    a statement expects of the year); `ProvincialGisAdjustment` the province's s. 8 adjustment of what it paid on a year
    not yet run; `GisYear` what the year asked of the calculator, once.
  - Room: `RoomBook` (`TfsaRoomBook`, `RrspRoomBook`). Searches: `IncomeFills` (on `common.solver.Root`), `IncomeCaps`.
    Reporting: `AccountsYearReport`, `YearWarnings`.
  - The corporations' funding dividends: `DividendLedger`, which builds three books, each with its own state, and reads
    the year's split from them: `FundingTiers` (the classes drawn by tier and levelled, the rooms and the searches
    within them, each draw and top-up paid), `DividendTyping` (the pools' typing, each dividend's kinds as paid in
    `TypedDividends`, and the retype after a capital dividend's excess) and `TrustPayoutBook` (the trusts' payouts
    booked and tried, the dependants' own slips and the split income through the trusts).
- `planning.household.drawdown`: `Drawdown` (the sources and what each is drawn for, income targets, `ConversionRule`s,
  each corporation's order) and `DrawdownPlanner`, which turns it into policies.
- `planning.household.funding`: what drawdown and the corporations hand the household's projector, with no logic of its
  own (`DrawdownPolicy`, `CorporateFunding`, `CorporateSource`, `DividendSplit`, `FundingClass`), and `TrustPaying`, the
  handle through which the household asks what a trust pays each beneficiary: decided once, by its T3
  (`planning.projection.trust.TrustPayouts.decided`, behind `RoundTrustPaying`), as `planning.trust.TrustPayout`s on its
  `TrustReceipt`s, so the household's books and the trust's return read one figure.

## `planning.corporation`

- `planning.corporation.model`: `Corporation` and its parts (its accounts are `planning.account`'s); `Associations`
  (each taxation year's related and associated corporations from the association calculator, the plan's facts mapped
  once a year asked, joined with the declared groups; built once a plan, `YearRunner.PlanInputs`, and booked in
  `CorporationsYear`). It is asked by a `TaxYear`: a corporation's own year for what s. 256(1) asks "in a taxation year"
  (one request per distinct year, so corporations sharing a year end share it), the calendar year (`TaxYear.calendar`,
  or a `Year`) for a person's or the household's; it never combines two answers (Principles: the calculator works s.
  256(1)). Its value-free view (`Held`: each year's request with the opening's values, its periods and holdings, for
  what reads no value, shared by a prepared plan's runs) serves readers before the run; a run's view (`valuedBy`) works
  each year's value results (`Grouped`: the groups, the response, the payer's shareholdings s. 186(4)'s connection
  reads) from what the corporations were worth at the last December 31 before the year (`Associations.Worth`), the first
  year and those before it at the opening. `CorporateTaxRequests` groups the calendar year's request from each member's
  own year's association, one associated in its own year alone with another of the request carrying it outside its group
  at a nil share.
- `planning.corporation.projector`: `OwnershipGraph` (`payersFirst`) and `CorporateProjector`
  (`DefaultCorporateProjector`), running every plan by taxation year (`CorporateFlow` sealed into `Scheduled` and
  `Booked`):
  - *Simulation parts:* wired over shared `SimulationBooks`, with separate state per concern — `InStepRun` (in step with
    the household), `ApartRun` (apart from it and past the plan's end), `CohortClosing` (opening, settling rounds,
    filing, and closing a cohort), `AcrossYearEnds` and `ReassessmentsAcross`, `TrustPayoutsByDate`,
    `OpenYearValuation`, `CalendarYears`, `OpenYears`, `DividendRoom`, `TaxationYears`, and `CorporationFacts`.
  - *Corporation state & cohort rounds:* each corporation has a `CorporationState` (ledgers, `CorporateBalances`,
    `NextOpening`) that opens each taxation year as an `OpenCorporateYear`, settled in `CohortRounds` over
    `Counterparties` until tax payments, pay-ups, and OBCA s. 38(3) limits agree. Where associated or connected
    corporations end their taxation years on different days in the same calendar year, `AcrossYearEnds` reads earlier
    closed returns (or `LastRunPools` / a stand-in copy) and `ReassessmentsAcross` (`CorporateReworks`) reassesses
    earlier returns once the later year closes, carrying `reassessedAcross` to `PaymentRounds` so the plan converges (or
    warns `CORPORATE_YEARS_NOT_SETTLED`).
  - *December 31 valuation of open years:* `CorporationsYear` reports closed taxation years (`corporations`),
    calendar-dated flows (`calendarBooked`), and December 31 state (`atYearEnd()`). Any taxation year still open on
    December 31 is valued read-only by `OpenYearValuation` (copying the run through December 31 and calling the
    calculator without mutating state, publishing trades, or recording pools), populating `CorporationsYear.valued` so
    net worth, estates, freezes, TOSI, and `ShareValues` never read a stale figure; reading an unvalued December 31
    throws.
  - *Supporting types:* `CorporateHolders`, `CorporateTaxPayments`, `CorporateYearReport`, `CorporateYearInputs`,
    `CorporateBookedFlows`, `CorporateYearRun` (funded via `planning.funding.FundingChain` and `CorporateFundingOrder`),
    `CorporateHst`, `MonthlyAccruals` (from `planning.business.BusinessAccruals`), `PayrollRemittances`,
    `PayrollTaxFlows`, `CorporateTaxRequests`, and `CorporateWarnings`.

## `planning.projection`

`ProjectionRequest`/`ProjectionResponse`, `PlanNormalizer` (the request made ready: resolved, validated), `DatedPlan`
(the plan normalized, its calendar known and its starts and ends dates: what the run and the report read, never a bare
request), `ProjectionEngine`, `RunInputs` (what a run takes besides the plan: its `Decisions`, answers in place of the
plan's own: the calendar's (`Decisions.Calendar`: a CPP or OAS start age, a retirement date, an income's end, put in the
normalized plan before its calendar is worked out, so a search's variant is the same plan, normalized and validated
once, with other answers), a year's pension split, and expenses it adds to the budget, the highest spending's extra,
projected on their own so the plan's preparation is shared; its market; its life expectancies; and the `PreparedPlans`
it shares with the runs it's made with: a search's or a stress test's, kept as long as they run, so their runs of one
plan normalize and prepare it once, while a projection on its own keeps nothing), `EventDates` (starts and ends that
follow the calendar made dates), `HouseholdTax` (the household's tax per year, a round's, on the run's
`HouseholdTaxFacts`, what it reads of the plan, built once where the run starts; its parts each keep their own:
`HouseholdGifts` the gifts booked, `SeparationIncomes` a separating couple's time married, `DependantReturns` the
dependants' own returns, `CarryForwardBooks` what each year carries into the next, one `CarriedIn` a year, and
`CarryBackBook` the carry-backs and reworks. A year's returns are worked by `HouseholdReturns`, a pure function of the
incomes asked and the year's `YearInputs`, the immutable value of all it reads of the round, and kept in a
`RequestCache` by both: nothing is forgotten by hand, since returns worked before a year changed are asked for by
another key after), `Estates` (each death's estate), the `FlowContributor`s, `BookedSpending` (a year's spending and
life insurance from the household's booked flows and the corporations' dated in it, `CorporationsYear.calendarBooked`),
`YearResults` (a year's response: each corporation's taxation year that ended in it as its row, net worth from the
corporations at its December 31, `CorporationsYear.atYearEnd()`), `ProjectionComparator` (`DefaultProjectionComparator`,
`POST /api/v1/projections/compare`, also shared by `StressEngine.compare` and `OptimizationEngine.compare`: projects two
plans in parallel or compares two `ProjectionResponse`s into `PlanSummary`, nominal and real `DeltaAmounts`, and aligned
`ComparisonYear` rows), `PlanInputSummarizer` (`DefaultPlanInputSummarizer`, `POST /api/v1/projections/input-summary`:
opening and start-year totals of incomes, household and corporate accounts with per-account cash/invested breakdowns,
debts, spousal loans, properties, and life insurance without running a full projection), and the request-level
cross-field constraints in `planning.projection.validation`.

`planning.projection.trust` is the trusts' engine, a sub-package of the projection's vertical: `TrustProjector` (the
bean, as the household and the corporations have their projectors) gives the trust rounds their start and each round's
trusts' years and what they found (`TrustRoundState`: payouts, what the investments earned, their trades; `same`,
`unsettled`), and the year runner the round's `RoundTrustPaying`, beside which it books a year's payouts, their split
income, loans' interest, transfers in and affiliations by those classes' own statics. Within: `TrustYears` (each trust's
years and its T3), `TrustAttributions` (s. 74.3, s. 75(2), one shared instance holding nothing of a run),
`TrustPayouts`, `TrustInvestments`, `ContributedProperty` and `ContributionTerms`, `MajorityInterest`,
`EstateIncomeTaxRequests`. It reads the projection's `DatedPlan` and `PlanRun`, and of the household's tax only
`YearEndTax.addSplit`; the trust rounds' loop, `YearRunner`'s and `PaymentRounds`' wiring stay in `planning.projection`.

## `planning.shareholder`

What's about people owning corporations, from both sides, used only by `planning.projection`; each takes the parts of
the plan it reads: `Tosi` (the years each person is free of TOSI, a `TosiFree` per corporation, and the dividends that
are split income), `CorporateAttributions` (the facts of the corporate attribution rule each year: its periods at the
`PrescribedRates`, the dividends on the shares; the `personal.attribution` calculator works it at the year end),
`Freezes` (the estate freezes in effect, each valued when it takes effect, `FrozenShares`), `ShareValuesAtYearEnd` (the
`YearEndValues` the run uses: each corporation's wind-up payout and each freeze's frozen value at a closed year's end,
valued by `ShareValues`), `FrozenTosi` (the TOSI of a corporation with a fixed-value class or a freeze in effect,
decided as each year starts on its holders valued at the year before's end), `SharesAtLastDeath` (the last death's
private-company shares, valued by `ShareValues`, taxed on the final return through `ReturnsTax`, which the projection's
`HouseholdTax` answers), `InheritedShares`, `ExcludedEmployments` (whose employment by a plan corporation EI Act s.
5(2)(b) or (i) excludes on a day, from the association calculator's holdings and related individuals, the household's
`IncomeProjector.ExcludedEmployment`), `ShareholderLoans` (the loans' scheduled repayments and the calls at a death),
`ClassDividendPayouts` (what dividends declared on share classes turn into) and `Affiliations` (a lookup of who is
affiliated with whom in the association response, a person's spouse from the plan's unions, and the capital property
request's year facts; it works no s. 251.1 rule of its own).

## Types that look alike

One type per concept. Types that look alike are kept apart only where they mean different things, and each one's Javadoc
says how it differs from the one it looks like.

- `common.Fraction` and `common.Ratio`, both a numerator over a denominator. A `Fraction` is a rate the Act gives as a
  fraction of small whole numbers (38 1/3% is 23/60), read from the reference files, never negative; a `Ratio` is a
  quotient the amounts make (a part over its whole, a share of a share), worked in the engine, never read or written,
  signed and of any size. Both give an amount times them rounded once; kept apart because one is the law's figure and
  the other the engine's arithmetic on the request's, and a reference file can't hold the second.
- The flows of the same name on the two sides (`HouseholdFlow` and `CorporateFlow`'s `RealizedGain`,
  `GiftedSecuritiesGain`, `InvestmentIncome`, `TaxInstalment`, `TaxBalance`, `Premium`, `DeathBenefit`, `DebtPayment`,
  `LoanRepayment`, `Deposit`, `Withdrawal`, `Transfer`, `Expense`). Each is a record of its side's sealed hierarchy,
  which permits only its own package's (JLS 8.1.6, an unnamed module), so a record in `planning.flow` can't be one, and
  each answers its side's questions (`findBillFrom`, `cashMoved`, `applyTo`, ...). Most also differ in what they hold: a
  person's gain says whose it is and its part on bonds (T1 Schedule 3), a corporation's death benefit its policy's
  adjusted cost basis (s. 89(1)), a person's `LoanRepayment` is the corporation repaying them where a corporation's is
  it repaying its shareholder, and each side has its own `Reason`. A wrapper around a shared record would change the
  trace's JSON and allocate one more object per flow, for none of that. What is the same is shared where it's worked
  out: `TaxCharacter`, `FlowOrigin`, `GainSource.origin()`.

## `planning.optimization`

`OptimizationEngine` (`POST /api/v1/optimizations`): a plan, its `DecisionVariable`s (sealed: `CppStartAge`,
`OasStartAge`, `EstateFreeze`, `FreezePayout`, `TrustAllocationChoice`, `RetirementDate`, `IncomeAmount`, `IncomeEnd`,
`LifeInsurance`, `PolicyOwner`, `PolicyAmount`, `DrawdownSplit`, `CppSharing`, `RrspDeductionFloor`, `RrifConversion`,
`LifConversion`, `LifUnlock`, `SourceOrder`, `StrategyChoice`, `CorporationClosing`, `GainsRealized`,
`SalaryTargetChoice`, `RespContribution`, `RespEapDrawdown`, `ChildGift` and the `SteppedVariable`s `PensionSplitShare`,
`IncomeFloor`, `IncomeCeiling` and `SharesRolloverElection`; each applies a choice to a `Variant`, the request and its
`Decisions`: a choice the projection has a decision for is one, the rest edit the request) and a `Goal`. `Trials` runs
each set of choices once, in parallel, through `ProjectionEngine.outcome`; a `SearchMethod` walks them (`GridSearch` up
to `GRID_LIMIT` combinations, else `CoordinateSearch` from the plan and the request's `starts` less one seeded random
choices; each says the most runs it takes, which `size` reports before a search); `Trial.bestFirst` ranks them: the
feasible first (no household or corporate shortfall), then by the goal's `order` (the score; for the earliest
retirement, the outcome's `retired` date first). A request's `minimumEstate` makes a plan leaving less after-tax estate
infeasible. A choice the plan's start has already made is refused (`DecisionVariable.closedChoices`, from the
projection's `PlanCalendar`).

The highest spending's score is its own search per candidate (`ExtraSpending`'s expense, doubled until it fails, then
halved to $1,000; every other candidate's galloping from the plan as given's answer, on `Threshold.Bracket`, the same
answer whenever more spending never makes a failing plan feasible again). Its guesses run in a chain, so while a batch
leaves cores idle it runs the guesses the next few steps could take together and takes the same steps from their
results.

A request's `stressCases` make a candidate feasible only if it's funded under each too (`StressEngine.runs`, projected
with the candidate's decisions in parallel: what runs together goes on `CommonBeanConfig`'s `parallelRuns`, a virtual
thread each, since a run waits on the runs it starts). A case never changes a score, only whether a plan is feasible, so
`Trials.best` projects a batch of candidates, then stresses them best first until one passes; those ranked below it keep
no stress result (`stressSkipped`, ranked between the feasible and the infeasible). A request's `reportedStressCases`
are run on the best plan only, held to nothing (`bestUnderStress`; not for a sweep's points); the highest spending can't
skip them: its stress runs decide its score.

`options` (`POST /api/v1/optimizations/options`) lists the decisions a plan offers a page, each family's from its own
builder reading the calendar's normalized plan (`PeopleOptions`, `DrawdownOptions`, `AccountOptions`,
`CorporationOptions`, `IncomeOptions`, `GainsOptions`, `LifeInsuranceOptions`, `DependantOptions`, `SweepOptions`,
`PensionSplitShare.offers`); what is a plan's own reads it as sent, since normalizing changes it. Each is an `Offer`:
every value it can take there and the plan's own, shaped as a result's choice; a result's `amount` and `change` are the
goal's measure, the tax positive, and its difference from the plan's. `sweep` (`POST /api/v1/optimizations/sweeps`) runs
the whole search again across a `Sweep` (sealed: `AssumptionSweep`, varying each rate of `Sweep.Assumption` —
`ANNUAL_RETURN_RATE`, `INFLATION_RATE`, `WAGE_GROWTH_RATE`, or `PRIME_RATE` — or `LawSweep`, running under the law as
written and under each `StressCase` that changes the tax rules alone), each point reporting the plan as given and the
best found there. `OptimizationEngine` also serves multi-goal comparisons (`goals` / `GoalComparison` with
Pareto-optimal finalists) and candidate inspection via `project` (`POST /api/v1/optimizations/project`) and `compare`
(`POST /api/v1/optimizations/compare`).

## `planning.simulation`

`StressEngine` (`POST /api/v1/simulations/stress`): a plan run through `planning.stress.StressCase`s, each making its
runs (`StressCase.runs`, each kind its own; the data can't see the projection, so a case's `Run` is its path, moved
deaths or changes to the law, which `CaseRun.inputs` makes `RunInputs`; an early death a run per taxpayer, history a run
per start year, a preset its case's runs with the presets' file among their tables). A path is a value (a `MarketCase`
is its own `Markets`; history's is its start year and the one `MarketHistory`), so runs under equal cases share their
preparation (`PreparedPlans`); a new kind of case is a `StressCase` that makes its runs. A change to the law is
`common.LawChanges` on the run's inputs, which the projection passes to every return, corporate tax year and wind-up it
works out (never read from a request's JSON); the tax code asks it for the rule in force, the law's own otherwise, so a
new kind of change is a `TaxRuleChange`, a question on `LawChanges` and the places that read the rule. The presets are
cases of the other kinds, stored in reference/planning/stress-cases.json (`StressPresets`); a request takes any kind,
its own cases each with an optional `name` the response gives back. `GET …/stress/presets` gives each preset's case, for
a plan's own to start from. A path follows the run's calendar (`Markets` gets the `Timeline`), and each run is a
`ProjectionEngine.outcome`, in parallel; the response puts each beside the plan's (`StressOutcome`).

## `app`

The application class (`CfoApplication`, importing each top-level config), the web configuration (`WebBeanConfig`), the
exception handler (`ApiExceptionHandler`), the local plans' and books' controllers (`LocalPlansController` and
`LocalBooksController`, backed by `LocalJsonFiles` when `financial.plans.enabled` / `financial.books.enabled` are true),
the controllers for the names of codes (`NamesController`) and the sources of a request's or response's amounts
(`SourcesController`, `AmountSources`, `AmountPaths`, `FieldRules`), the provinces' configs (`ProvincesBeanConfig`,
`OntarioBeanConfig`) and the idle shutdown (`IdleShutdown`), beside the sub-packages below.

### The OpenAPI spec

`app.openapi` generates the live OpenAPI 3.1 spec at `/v3/api-docs` via springdoc (spec only, no Swagger UI, not
committed to git): `OpenApiBeanConfig` assembles `OperationIds`, `AreaTags`, `ErrorResponses`, `DefaultSchemaNames`,
`PolymorphicSchemas`, `SchemaModelResolver`, and `FieldSchemas` (merging `app.guide.Guide.fields` and `AmountSources`
into property descriptions and `x-sources`). The spec contract, naming, formats, and `OpenApiSpecTest` / `commands.tsv`
rules are in [docs/api.md](api.md) (`The OpenAPI spec`).

### The guide

`app.guide` is the guide (docs/ui.md, Help, has the files' format): `Guide` reads `guide/<area>/<section>.md`, parses
each with commonmark-java and renders it for the pages (`GuideHtml`, the `::: page` blocks kept) or as Markdown for a
model (the `::: api` blocks kept, links as `guide://<area>/<section>`). `GuideTag` is the tags (`{ref}`, `{source}`,
`{example}`, `{icon}`, `{#id}`), `AudienceBlockParser` and `TagInlineParser` the extensions; a figure is read from the
reference data (`ReferenceFigures`): the latest year's, or a year's with `?year=` (a file with `{year}` in its name
gives that year's, else the latest earlier one it has, as the calculators' years do; a year before its first is a 400,
the year field's error; a file without `{year}` is the same every year). The pages always show the latest.
`GuideBeanConfig` reads the files (from `src/main/resources/guide` each request when the app runs in the project, else
once from the classpath) and hands the texts to the guide, so only it touches Spring; `Guide.fields` gives the sections'
closing `## Fields` lists (schema.property to text) to `app.openapi.FieldSchemas`; `GuideController` serves
`GET /api/v1/guide` (`?format=text`: a tab-separated line a section, `area/name`, title and its operationIds, for the
command line) and `GET /api/v1/guide/sections/{area}/{section}?format=&year=`.

### The MCP server

`app.mcp` is the MCP server (Spring AI's, stateless): each calculator vertical declares its tool as a
`common.tool.CalculatorTool` bean beside its controller (its endpoint's operationId as its name, whose summary and
description in the spec are the tool's title and description (`ToolSchemas`; a tool whose operation has neither fails at
start), the guide's section on its inputs, its request type and what its endpoint calls), and `McpBeanConfig` makes
every one an MCP tool (`CalculatorTools`) and the guide's sections resources (`GuideResources`,
`guide://<area>/<section>`, and at a year's figures the resource template `guide://{area}/{section}?year={year}`; each
tool cites the section whose `operations` include its name). The plan's tools are `PlanTools`', each answering less than
its endpoint, to fit a model's context: `projections` takes a plan and `years` (`planning.projection.YearRange`, as the
endpoint's `?years=`, none when left out) and gives the projection's `summary`, `warnings` and those years;
`projections-compare` (`POST /api/v1/projections/compare`) gives two plans' side-by-side lifetime summaries, nominal and
real deltas, and aligned calendar years; `simulations-stress` the endpoint's answer; `optimizations` its answer with the
best five runners-up, the search stopped after a minute (a call can't be followed or stopped as the page's is); a plan
tool adds what it does of its own after the operation's description. `ReferenceResources` gives the lists a request's
codes come from (the plan's provinces, the stress presets, the locked-in jurisdictions), as their endpoints do;
`ToolCalls` what the tools share. A tool reads its arguments with the API's mapper and answers with it, so it takes and
gives exactly the endpoint's JSON, the answer both as the tool's structured content and as text; an invalid request is a
tool error listing the 400's errors (`common.validation.JsonErrors`, shared with `ApiExceptionHandler`). The SDK's own
check of the arguments against the schema is off: validation is the calculator's, as for the endpoint. The SDK reads the
arguments through a mapper that leaves out nulls, so a field sent as null is one left out, matching `common.Json` on the
REST endpoints.

A tool's input schema (`ToolSchemas`, `DefaultToolSchemas`, built from the live OpenAPI spec via `OpenApiSpec`) is its
request type's schema with every schema it reaches copied into its own `$defs`, so it stands alone: a property marked
`readOnly` left out, `writeOnly` and `discriminator` (OpenAPI's, not JSON Schema's) dropped, each kind's `_type` staying
a required `const` (its subtypes one object each), and `additionalProperties: false` added to an object with properties.
Each value type is the JSON it's written as (`Money`, `Rate`, `Factor` numbers, ids strings, `Year` an integer), a field
is required where validation holds it non-null and neither a `@Builder.Default` nor normalization fills it, the
constraints' bounds are kept, and its `@FormLine` or `@Statute` is its description ("GST34 101, Sales and other
revenue"), so a model can match a slip's box or a return's line to the field; the `x-sources` are left out (the
descriptions say it). A tool is named by the operation it calls and finds its schema by it, the operation's body's
schema being the request type's; the `projections` tool wraps the `ProjectionRequest` as `plan` beside its `years`; a
GET's request is its operation's query parameters. Each tool's output schema is its response type's from the same spec,
but a property marked `writeOnly` left out instead, open to fields it doesn't name and requiring only a kind's `_type`
(the API's mapper leaves an empty value out); the SDK checks every answer against it (a few milliseconds for a
projection in full) and makes a mismatch a tool error.

What each amount a tool answers is, its form line, statute or the planner's own figure by its path in the response, is a
resource of its own (`cfo://results/<tool>`, from `app.AmountPaths`: Jackson's view of the response type as written, a
polymorphic part's types, each province's, found on the classpath, each path's sources structured as `AmountSource`s and
written as their text). The same walk answers `GET /api/v1/sources/{operationId}` (`app.SourcesController`), an
operation's request's and response's sources by path, for a page to label its inputs and results with: the operation
found by its id in the commands' table, its types from the handler method serving it, an `@OnForm` part's lines its
form's only, as the MCP resources have them (the spec's `x-sources`, a schema shared by every use, has every form's).
`McpServerTest` calls each calculator scenario's request as its tool and compares it with its endpoint's answer (the
projection's with its `years`), checks every valid one against the schema and every scenario's answer against its tool's
output schema, and checks that every tool, resource and result-amounts resource the server exposes is well-formed and
free of OpenAPI-only keywords.

### The command line

A POSIX shell script, `src/main/dist/bin/cfo`, that needs only `sh` and `curl` (usage: README.md): each operation is a
command by its operationId, read from `src/main/resources/api/commands.tsv` (its id, method, path and summary, which
`OpenApiSpecTest` keeps the live spec's; `-Dopenapi.update=true` rewrites it). A body is `-f <file>` (`-f -` stdin, only
when asked: an agent's shell has a stdin that may never close). It calls `CFO_URL` when set; otherwise its own app on a
fixed port (`CFO_PORT`, 8765), not a free one, so two commands starting it at once start one app (the second can't bind)
and it never takes the owner's on 8080, which may be another commit's. It starts the app in the background from the
folder above `bin/` (whose `plans/` the app reads) with `financial.idle-shutdown` set: `IdleShutdown`, a filter that
notes each request and stops the app once none has run that long (unset, the owner's and the tests' never stop). The
app's start is paid by a session's first command, a curl by each after. `maven-assembly-plugin` makes
`target/cfo-<version>-cfo.tar.gz` at `package` (`bin/cfo`, `lib/cfo.jar`, `lib/commands.tsv`). `cfo help` reads the
guide from `GET /api/v1/guide?format=text` (tab-separated lines, which `sh` reads with `awk`, where the JSON would need
a parser). `CfoScriptTest` runs the script against the test's app (`CFO_URL`). Not a Java or Node client: `sh` and
`curl` are everywhere the app runs, and Node would be a requirement of its own; nor the app run per command, which would
pay its start on each.

## Kept in planning, and why

What looks like a calculator's law but stays in `planning`, so it isn't proposed as a move out of the projection again:

- Choices: `IncomeCaps`, `IncomeFills`, `PaymentFunding.capTaxableDraws`, the RRSP deduction chosen, `DividendElections`
  (the excess is the calculator's), `PoolDividends` and `DividendTranches` (which pools, their order and tranches; each
  pool's balance and its RDTOH recovery are the calculator's), the funding order, which year a loss is carried back to.
- `planning.investment`'s s. 47(1) pooling, cost on a sale and return of capital (`Portfolio`): the shared bookkeeping
  AGENTS.md puts there, mutated on every step.
- Spouse and relatedness in `LifeEvents` (`findSpouseAtDeath`, `isRelated`, `maritalStatus`) and `Taxpayer.provinceIn`:
  the forms' questions answered from the plan's events, read per flow.
- `Account.transfersDirectlyTo` and `TaxCharacter`'s mappings: they classify; the calculators tax.
- A person's loss on a plan corporation's shares at its closing and at a freeze's redemption less the dividends received
  on them (s. 112(3)(a), (7): `CorporateHolders.personsGainOrLoss`, `RedemptionSplit.lessDividends`,
  `FreezeRedemptionTracker`), and s. 112(3.01)'s tests on them (`PersonsExcludedDividends`): the rule is `capital`'s
  `ShareLoss`, one function every caller shares (the capital property calculator, the corporate tax calculator's
  wind-up, the shares-at-death calculator), so the law isn't worked twice; the projection gives it the facts only the
  plan holds (which dividends were received on which shares, by class and by day, the holders on each day, s. 112(7)'s
  old shares). No calculator takes these dispositions whole: the corporate tax calculator works the corporation's T2,
  not a person's T1, and the capital property calculator models trades of securities, not s. 84(2) or (3) proceeds, s.
  112(7) or s. 40(3.6), and runs on each owner's year after the run, while a redemption's loss is needed within it (s.
  40(3.6)(b)'s addition to the cost of the shares left, the next redemption's cost). A death's is the shares-at-death
  calculator's.
- `Freezes`, `ShareValues`' valuation, `InheritedShares`, the wind-up's loss pass-up (s. 88(1.1), (1.2)) once the
  calculator's wind-up has found the parent (`parentId`), the s. 227(4) trust, the instalment and remittance dates (the
  calculators'), and the separation income `HouseholdTax` sends the calculator.
