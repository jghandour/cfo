# Stress cases and the simulation

## Scope

- Not covered: docs/model/README.md, Scope.

## Stress cases

- The presets are fixed paths and lives (reference/planning/stress-cases.json): a market path's returns are excess
  returns over each investment's expected one, compounded with it ((1 + expected) × (1 + excess) − 1: −30% takes a fund
  expected at 6% to −25.8%), one excess a year for every investment (no asset classes; one expected to earn 0% earns the
  excess), cash keeping its rate; after the path, the assumptions again. Compounded, a history's excesses (below) take
  each investment to its expected return played whole, as its inflation does the plan's. A holding's yields accrue at
  the return it earns on the path, each year's ((1+r)^t − 1) / r on what it's worth then, so a crash lowers what it pays
  with its value and never makes it negative. A property isn't an investment here: it grows with its growth (shelter
  costs, inflation or its own rate), so a path moves it only through its inflation.
- History (HISTORICAL) replays each year since 1928 in a run of its own, from the retirement (the start for a plan
  already retired), until the data ends (2025), then the assumptions (reference/planning/market-history.json):
  - Returns are the S&P 500's total returns (dividends in, US dollars; Damodaran's compilation), standing in for every
    investment: no free annual series of Canadian total returns goes back that far. Inflation is Canada's, Statistics
    Canada's annual average CPI (a year's over the year before's).
  - Each year is a departure from the history's own geometric average, around the plan's assumptions: the excess is (1 +
    the year's return) ÷ (1 + the average) − 1, inflation (1 + the plan's) × (1 + the year's) ÷ (1 + the average) − 1.
    The whole history then compounds to the plan's own rates; a plan more or less optimistic than history keeps its
    view, and history gives the sequence. Inflation as it was would be harsher in the 1970s, but would set their levels
    against today's assumption.
  - A case reports one row: how many start years ran short, which, and the worst start year's outcome, the one short by
    the most in real dollars (with none short, the one leaving the least to heirs in real dollars; start years run under
    different inflation, so nominal dollars don't compare).
- A run counts as funded (`funded: true`, and passing a search's `stressCases`) only when both the household and its
  corporations paid everything and the books settled (no `firstHouseholdShortfallYear`, no
  `firstCorporateShortfallYear`, and no warning in `unsettled` where `Solver.leavesBooksApproximate` is true, matching
  base feasibility); otherwise `firstShortfallYear` reports the earliest such failure year, while
  `firstHouseholdShortfallYear`, `firstCorporateShortfallYear`, and `unsettled` (solver warnings including missed
  targets) are reported separately on `StressOutcome`.
- `POST /api/v1/simulations/stress/project` projects a single `StressCase` in full (`ProjectionResponse`, optionally
  selecting `personId` for per-taxpayer cases or `startYear` for historical cases), and
  `POST /api/v1/simulations/stress/compare` compares that single stress run side by side against the baseline plan via
  `ProjectionComparator` (`ProjectionComparison`).
- Lives and law, not the market (reference/planning/stress-cases.json): LONGEVITY has every taxpayer planned to die
  younger live to 100; EARLY_DEATH has each taxpayer, in a run of their own, die five years after their own retirement
  (after the start if already retired), one planned to die sooner keeping their own age. TAX_RULES
  (CAPITAL_GAINS_TWO_THIRDS) changes the law from the plan's second year (`lawChanges`, which reach a request only from
  the projection): capital gains included at two-thirds, an individual's or a graduated rate estate's first $250,000 of
  a year's net gains at one-half (taken as fixed), a corporation's and other trusts' all at two-thirds (the CDA taking
  one-third), net capital losses of other years used at the year's rate (s. 111(1.1)); the 2024 federal proposal
  (Finance Canada's August 2024 legislative proposals, s. 38.01), withdrawn in 2025, so a law that was proposed, not an
  episode.
