---
title: "Optimize"
order: 27
operations:
  - optimizations
  - optimizations-options
  - optimizations-size
  - optimizations-sweeps
  - optimizations-project
  - optimizations-compare
  - optimizations-searches-get
  - optimizations-searches-delete
---

Searches the decisions you tick for the plan that does best by a goal, starting from your current plan (amounts in real
dollars by default, toggled in the header).

### Goals & constraints

Select one or more goals to compare winning strategies side by side (the Optimize page selects all six goals by
default): *Most to heirs* (the after-tax estate plus the family's corporate shares); *Most to estate* (the net after-tax
estate at the final death); *Highest spending*, the most extra annual spending you can sustain on top of your budget
(rising with inflation, to the nearest {source "the search rounds to it": $1,000}, with *Extra spending starts* set to
*From retirement* or *From plan start*); *Earliest retirement* (soonest feasible retirement dates, then least working
time, then most to heirs); *Least tax* (lowest lifetime personal and corporate tax); and *Latest shortfall* (for a plan
that can't pay for everything, pushing any funding gap as late as possible). When more than one goal is selected, a
*Goal comparison* table lists the distinct winning and trade-off (Pareto-optimal) strategies across the selected goals,
sharing runs across goals that use the same estate objective.

Only plans that pay for everything count as feasible: the household's spending and what each corporation owes. Under
*Goals & constraints*, you can also require a *Minimum after-tax estate* and a *Minimum annual reserve* in accounts the
household can draw without tax (cash, TFSAs and non-registered accounts) at every year end, and expand *Stress cases to
hold to* to pick stress presets a winning plan must stay funded under (in the API, `stressCases` and
`reportedStressCases`).

### Decision levers

*Decision levers* groups the offered choices into six collapsible categories: *Retirement & Pensions* (retirement dates
now or up to five years later, CPP and OAS start ages not yet reached — enabled by default — and CPP sharing), *Drawdown
& Splitting* (named drawdown presets, funding source order including corporate capital or RDTOH-recovering dividends,
couple registered drawdown split, pension split share, and each income target's floor and ceiling), *Registered
Accounts* (how far down each person's RRSP deduction is held, RRIF and LIF conversions, LIRA unlocking, RESP
contribution mode, and RESP EAP drawdown policy), *Corporations & Estate* (salary targets, salary-versus-dividend mix
via the API's `SalaryDividendMix`, corporate dividend amounts and end dates, gains realized, when a held corporation
closes, estate freeze timing and payout mode, s. 70(6.2) private-corporation share rollover elections, and discretionary
trust income allocations), *Insurance* (holding each policy, its owner, and its death benefit), and *Dependants & Gifts*
(yearly parental gifts to child accounts). Use *Expand all*, *Collapse inactive*, *Defaults*, or *Clear all* to manage
levers, and click value chips under any enabled lever to narrow what is tried; the plan's own choice (tagged *plan*) is
always tried. A floor, a ceiling, a pension split's share and a s. 70(6.2) share election are also refined between the
listed values: once the listed ones are searched, the search narrows in between the best one's neighbours to the nearest
{source "the optimizer offers it": $1,000} (a floor or ceiling), {source "the optimizer offers it": 5%} (a share) or
about {source "the optimizer offers it": 1%} of the class's shares (at least one whole share, for a s. 70(6.2)
election), about eight more plans each.

### Running it

Below *Decision levers*, the run bar previews the search size before you start: up to 256 combinations, the search tries
every combination; above that, it searches one decision at a time from your plan and, where decisions may interact,
additional random starts chosen automatically (1 start when a variable already provides its own starts, such as named
strategy presets, or fewer than 4 decisions are varied; otherwise 3 starts; in the API, `starts` can override this from
1 to 10). **Run optimization** (or **Run sweep** when a sweep is chosen) starts the search and shows live progress
(*plans tried*); **Stop** ends a long run early and returns the best plan found so far. Each plan tried is a projection,
so a search takes seconds to a minute (the API also supports polling progress and stopping a named search via
`searchId`).

### Results

When comparing multiple goals, *Goal comparison* appears first with each goal's winning strategy, non-dominated
trade-off (Pareto) strategies, and your *Current plan*. Next, *Best plan found* (or *Best for ...* for the primary goal
in a multi-goal run) summarizes the winning result, its difference from your current plan, and its choices. When stress
cases are held to, *Best plan under stress* shows how the winning plan fares under each case. *What each decision is
worth* (sensitivity analysis) changes one decision of the best plan at a time, the rest as the best has them, to its
next best value among the plans tried, and shows what that costs: a decision marked *Near best*
({source "the optimizer reports a difference under it": 0.1%} or less from the best) hardly matters, while one that
costs a lot is worth getting right (decisions with no other value tried, or from a stopped search, are omitted). *Other
plans tried* compares the best plan, every runner-up tried (ranked best first), and your *Current plan*, each with its
status (*Feasible*, *Stress skipped* when skipped in stress testing because a plan that passed already ranked higher, or
*Infeasible*), choices, and difference from your baseline.

### Apply

**Apply to plan** (or **Apply** on a row in *Goal comparison* or *Other plans tried*) writes a candidate's choices into
your current plan (listing any that need manual editing), then re-run **Forecast** to update **Results**.

### Check the answer at other rates or tax rules

Under *Goals & constraints*, *Sweep across* lets you run the same search across assumption rates or tax-rule changes
(and via the API at `/api/v1/optimizations/sweeps`), switching the run button to **Run sweep** and showing *Sweep
results* when done. An *assumption sweep* (`AssumptionSweep`) runs the same search at each selected *Investment return*
(`ANNUAL_RETURN_RATE`), *Inflation* (`INFLATION_RATE`), *Wage growth* (`WAGE_GROWTH_RATE`, moving the YMPE, the RRSP
dollar limit, and pay set to grow with them), or *Prime rate* (`PRIME_RATE`, governing variable-rate debts with a
`primeSpreadRate`), or with no decision enabled, your plan as entered at each rate. A *law sweep* (`LawSweep`, *Tax
rules* in the UI) searches again under the law as written and under each selected tax-rule change (stress cases that
change the law alone), one row each: whether the best plan would change if the law did. A stress case of tax rules
searched with it lays its change over the row's.

## Fields

- `OptimizationEngine.ChoicesRequest.choices`: each decision to apply, with its single chosen value (omit unchanged
  variables whose list is empty).
- `OptimizationEngine.CompareChoicesRequest.baselineChoices`: each decision applied to Plan A, with its single chosen
  value (empty uses the plan as given).
- `OptimizationEngine.CompareChoicesRequest.comparisonChoices`: each decision applied to Plan B, with its single chosen
  value (empty uses the plan as given).
- `OptimizationEngine.OptimizationRequest.goal`: what the search maximizes, e.g. the after-tax estate (the default);
  used when `goals` is empty.
- `OptimizationEngine.OptimizationRequest.goals`: one or more goals to optimize and compare together (shares runs across
  goals with the same estate objective and returns `goalComparison`).
- `OptimizationEngine.OptimizationRequest.extraSpendingFrom`: for HIGHEST_SPENDING, when the extra spending starts: from
  retirement (the default), or from now.
- `OptimizationEngine.OptimizationRequest.starts`: where a search too large for every combination starts: the plan as
  given and this many less one random choices (1 to 10); more finds a better plan where decisions interact, at that many
  times the runs. Empty: chosen automatically (1 when named strategy starts are present or fewer than 4 decisions are
  varied, else 3).
- `OptimizationEngine.OptimizationRequest.minimumEstate`: a plan is feasible only if it also leaves at least this
  after-tax estate, in start-date dollars; empty, any.
- `OptimizationEngine.OptimizationRequest.minimumReserve`: a plan is feasible only if at every year end the household
  keeps at least this in accounts it can draw without tax (cash, TFSAs, non-registered); empty, none.
- `OptimizationEngine.OptimizationRequest.searchId`: names the running search so its caller can poll progress and stop
  it via `/api/v1/optimizations/searches/{id}`; empty, neither.
- `OptimizationEngine.AssumptionSweep.assumption`: the assumption varied: `ANNUAL_RETURN_RATE`, `INFLATION_RATE`,
  `WAGE_GROWTH_RATE`, or `PRIME_RATE`.
- `OptimizationEngine.AssumptionSweep.rates`: the rates to run the same search at, one result for each.
- `OptimizationEngine.LawSweep.cases`: the changes of the tax rules to run the same search under, each a stress case
  that changes the law alone (a TAX_RULES case, or a preset that is one), one result for each after the law as
  written's.
- `RetirementDate.dates`: the retirement dates to try.
- `CppStartAge.ages`: the ages to start CPP at, each tried.
- `OasStartAge.ages`: the ages to start OAS at, each tried.
- `CppSharing.shared`: whether CPP pension sharing is tried on, off, or both.
- `PensionSplitShare.shares`: the shares of the pension split to try (0 to 1).
- `PensionSplitShare.stepShare`: the search also tries the shares between the best one's neighbours, each a multiple of
  this; empty, the listed shares alone.
- `DrawdownSplit.splits`: the splits of a couple's registered draws to try.
- `RrspDeductionFloor.floors`: how far down each person's RRSP deduction is held, each tried.
- `IncomeAmount.incomeId`: the income whose yearly amount the search varies.
- `TrustAllocationChoice.trustId`: the discretionary trust whose income allocation the search varies.
- `IncomeAmount.amounts`: the yearly amounts to try for it.
- `IncomeFloor.targetId`: the income target whose floor the search varies.
- `IncomeFloor.floors`: the floors to try for it.
- `IncomeFloor.step`: the search also tries the floors between the best one's neighbours (the plan's own among them),
  each a multiple of this; empty, the listed floors alone.
- `IncomeCeiling.targetId`: the income target whose ceiling the search varies.
- `IncomeCeiling.ceilings`: the ceilings to try for it.
- `IncomeCeiling.step`: the search also tries the ceilings between the best one's neighbours (the plan's own among
  them), each a multiple of this; empty, the listed ceilings alone.
- `IncomeEnd.incomeId`: the income whose end the search varies.
- `SalaryTargetChoice.incomeId`: the salary whose target the search varies.
- `SalaryDividendMix.salaryIncomeId`: the corporate salary whose salary-versus-dividend split the search varies.
- `SalaryDividendMix.dividendIncomeId`: optional paired dividend income from the same corporation for the same person;
  left out, a yearly dividend income is synthesized when the dividend share is positive.
- `SalaryDividendMix.dividendType`: dividend type for a synthesized dividend income (`NON_ELIGIBLE` by default).
- `SalaryDividendMix.salaryShares`: shares of total fixed compensation paid as salary (0 for all dividends, 1 for all
  salary).
- `SalaryDividendMix.stepShare`: optional step between the best listed shares for Fibonacci search; empty, the listed
  shares alone.
- `StrategyChoice.Preset.strategy`: the named strategy it applies in place of the plan's order of sources, split and
  income targets.
- `StrategyChoice.Preset.split`: the split it applies.
- `SourceOrder.Order.rule`: how it moves a group of sources (or corporations' pools) to the front or the back of the
  order.
- `LifUnlock.unlocked`: whether unlocking a LIRA is tried on, off, or both.
- `LifeInsurance.policyId`: the policy whose being held the search varies.
- `LifeInsurance.held`: whether the policy is held, tried with and without.
- `PolicyOwner.policyId`: the policy whose owner the search varies.
- `PolicyOwner.owners`: the owners to try, each a person or corporation in the plan.
- `PolicyAmount.policyId`: the policy whose death benefit the search varies.
- `PolicyAmount.Coverage.deathBenefit`: a death benefit to try.
- `PolicyAmount.Coverage.premium`: the premium of that death benefit.
- `PolicyAmount.Coverage.scaled`: the coverage is the policy's own scaled, not a quote.
- `SharesRolloverElection.shareClassId`: the share class held; empty for the corporation's estate freeze's new shares.
- `SharesRolloverElection.electedShares`: the share counts elected out of the spousal rollover (s. 70(6.2)) to try,
  between nil and the holder's shares of the class (whole shares, or all of the class).
- `SharesRolloverElection.step`: the search also tries the whole-share counts between the best one's neighbours (the
  plan's own among them), each a multiple of this; empty, the listed counts alone.
- `RespContribution.modes`: the RESP contribution modes to try (`NONE`, `ANNUAL_CESG` for the current year's regular
  annual basic CESG ceiling, `CESG_CATCH_UP` using unused CESG carry-forward room).
- `RespEapDrawdown.policies`: the RESP school-year drawdown policies to try (`MANUAL`, `LOW_INCOME`, `FULL_ROOM`),
  comparing educational assistance payments against leaving contributions for tax-free refunds.
- `ChildGift.amounts`: the yearly parental gift amounts to try for a child dependant's account, in start-date dollars
  (leaving any child-benefit transfers to that account unchanged).
