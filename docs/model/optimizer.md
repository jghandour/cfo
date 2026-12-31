# The optimizer

## Scope

- Not covered: docs/model/README.md, Scope.

## Insurance

- Optimize tries each policy with and without, with each owner (a corporation its own beneficiary, never paying for a
  person's; a person keeping a person the policy names, else their own) and at other death benefits: the policy's
  quotes, else half, one and a half and twice its own with the premium in proportion (marked scaled: a guess until
  quoted); the cost base, and a permanent policy's values by year, follow the benefit in proportion.

## Values between those listed

- A floor, a ceiling (`INCOME_FLOOR`, `INCOME_CEILING`, with `step`), a pension split's share (`PENSION_SPLIT_SHARE`,
  with `stepShare`), a corporate salary-versus-dividend mix (`SALARY_DIVIDEND_MIX`, with `stepShare`), and a first
  death's s. 70(6.2) election on private-corporation shares (`SHARES_ROLLOVER_ELECTION`, with `step` in whole shares)
  are also tried between the values listed. The listed values are searched first (every combination up to 256 of them,
  else one variable at a time: `SearchMethod.GRID_LIMIT`); then each such variable in turn, the others as the best has
  them, is searched between the best value's neighbours on its line (the values listed and the plan's own, where it has
  one: a floor's or ceiling's amount, or the shares elected on the holding, never the split's rule), over the multiples
  of its step. A plan page's search offers $1,000 for a floor or ceiling, 5% for a share, and about 1% of the class's
  shares (at least 1 whole share) between nil, quarters and all of the class for a s. 70(6.2) election, on by default (a
  planner's precision, at about eight more plans each).
- The search between is a Fibonacci search (golden-section on whole steps): about log₁.₆₁₈ of the steps in the bracket,
  one plan each (a $30,000 bracket at $1,000: 9), with the stress cases run as the search's comparisons rank them
  (Trials.best). It compares plans, never scores them: a plan's rank is lexicographic (funded under the stress cases,
  then the goal), which no number with a slope bound stands for, so `common.solver.Optimum` (Piyavskii–Shubert, global
  over a declared steepest slope and noise) can't take it, and its grid and kink splits would run several times the
  plans, each a whole projection and its stress cases.
- Golden-section assumes the goal rises to one best and falls between the two neighbours. The listed values are where
  the goal turns most (a band's top, the OAS recovery threshold): between two, the taxes either side of a fill trade a
  marginal rate now against one later, and the goal is close to one hump. Where it isn't (a health premium's steps, a
  benefit's cliff, whole-dollar ties) the search settles on a local best: never below the best listed, which the runs
  keep, the best of every run winning. `SteppedSearchTest` checks a fill's against every $100 in its range.
- One pass, variable by variable: stepped variables that interact are each found with the others held, not together.
- The most runs a search reports (`mostRuns`) counts each stepped variable's widest bracket: its Fibonacci probes, the
  bracket's ends and its middle.

## Multiple goals and automatic starts

- A request may pass one or more `goals` (otherwise `goal` alone is searched). Evaluations are cached across goals by
  `(effectiveChoices, estateObjective)`, so goals sharing an `EstateObjective` (`MOST_TO_ESTATE` with
  `EARLIEST_RETIREMENT`; `MOST_TO_HEIRS` with `LATEST_SHORTFALL`) reuse the exact same projection and stressed runs,
  while distinct objectives still share `PreparedPlans`. `HIGHEST_SPENDING` runs its spending search only for its own
  search and for the final comparison table's finalists.
- The comparison table (`goalComparison`) lists each goal's winner, the plan as given, and up to eight non-dominated
  (Pareto-optimal) runners-up from the non-spending candidate pool, cross-scored across every requested goal.
- When `starts` is omitted on a search larger than `SearchMethod.GRID_LIMIT` (256 combinations), `CoordinateSearch`
  chooses `1` when any variable already starts searches or fewer than 4 variables are varied, and `3` otherwise.

## Sweeps

- A sweep runs the whole search again at each point, the rest of the plan as given: an assumption's rates (`ASSUMPTION`:
  the annual return, inflation, wage growth or prime rate), or the law (`LAW`): the law as written, always the first
  point, then each change of the tax rules asked for. A law's change is a stress case that changes the law alone (a
  `TAX_RULES` case or a preset that is one, today `CAPITAL_GAINS_TWO_THIRDS`, docs/model/stress.md); one that moves the
  market or a life is refused. Every run of the point's search is under its change (the plan's, the highest spending's
  guesses, each stress case's), a stress case's own change of the same rule taking its place (`LawChanges.then`). The
  options offer the presets and the plan's own cases that change the law alone.
