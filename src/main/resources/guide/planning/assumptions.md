---
title: "Assumptions"
order: 1
operations:
  - projections
  - projections-band-choices
  - projections-calculator-requests
  - projections-provinces
  - projections-input-summary
---

### Start date

The day the plan starts from, and the date of the balances you enter. Empty: today. The first year's return is still the
whole year's: the pay, CPP and OAS, the incomes from outside the plan and the dividends of a corporation in the plan
dated earlier that year are on it (your balances and the corporation's already hold them, so they move no money; the
corporation's return takes its dividends too), and so is the GIS or Allowance paid before the start that you give
([GIS and Allowance before the start](../planning/room.md)), and an account's interest and distributions before the
start ([Slips before the start](../planning/accounts.md#slips-before-start)).

### Inflation

The Bank of Canada targets {source "the Bank of Canada inflation target": 2%}; FP Canada's projection assumption
guidelines (2026) use {source "FP Canada Projection Assumption Guidelines 2026": 2.1%}. Amounts that grow with inflation
follow it, and real dollars are measured by it.

### Wage growth

How fast average wages grow. The YMPE and YAMPE (the earnings CPP is paid on, and so the CPP pension), the EI maximum
and the RRSP dollar limit follow it, and so does a salary that grows with wages. Empty: inflation +
{ref planning/guidelines.json:wageGrowthOverInflationRate as=percent}, as FP Canada's guidelines have it.

### Shelter costs

Rent, property tax, home insurance and upkeep, for expenses set to grow with shelter costs, and the value of a principal
residence growing with them (its default; *Grows* on the property). Empty: inflation +
{ref planning/guidelines.json:shelterOverInflationRate as=percent}, FP Canada's figure for a primary residence's
appreciation and rents.

### Government indexing

What the law indexes to the consumer price index: tax brackets and credits, benefits (CPP and OAS in pay, the GIS, child
benefits) and their thresholds, and the TFSA limit. Empty: inflation, as the law has it. Set it lower to see what
happens if governments index less than prices rise (bracket creep). Amounts the law doesn't index stay fixed either way.

### Returns

The yearly return, after fees, for accounts without their own: chequing (usually little or nothing), savings (a
high-interest account pays more, taxed each year) and investments: TFSAs, RRSPs, LIRAs and LIFs, non-registered accounts
and corporations' investments. A balanced portfolio is often planned at {example 4-6%} nominal; be conservative.
Chequing and savings default to none; leave Investments empty and each investment account needs its own return.

### Stress cases and rates to check

The stress cases Optimize must pass, and the other returns and inflation rates it checks its answer at: see
[Optimize](../planning/optimize.md).

## Fields

- `ProjectionRequest.startDate`: the date the plan starts on, and the date real dollars are in; empty, today.
- `ProjectionRequest.cppSharing`: apply for CPP pension sharing as soon as the law allows it.
- `ProjectionRequest.harvestLosses`: each December 31, sell non-registered holdings worth less than they cost and switch
  to a similar fund (a similar fund below its cost back to the security), so the loss offsets gains, this year's,
  carried back or forward (default true).
- `ProjectionRequest.corporationsWoundUpDaysAfterLastDeath`: the days after the last death the estate winds the
  corporations up, a planner's convention within the first three taxation years (1 to 1,095); left out, the day after.
- `Assumptions.inflationRate`: yearly inflation, nominal.
- `Assumptions.wageGrowthRate`: average wages' growth, nominal: what the YMPE, YAMPE, EI maximum and RRSP dollar limit
  follow beyond the published years, and an amount growing with wages; empty, filled in by the plan.
- `Assumptions.shelterRate`: growth of shelter costs (rent, property tax, home insurance and upkeep), and of a principal
  residence without its own growth; empty, filled in by the plan.
- `Assumptions.indexationRate`: what the law indexes to the CPI: tax brackets and credits, benefits and their
  thresholds, CPP and OAS in pay, the TFSA limit; empty, inflation.
- `Assumptions.annualReturnRate`: the nominal annual return, net of fees, for investment accounts and corporations'
  investments without their own; empty, each investment account needs its own and a corporation's investments earn none.
- `Assumptions.chequingReturnRate`: interest on chequing accounts, a corporation's too, without their own rate; empty,
  none.
- `Assumptions.savingsReturnRate`: interest on savings accounts without their own rate; empty, none.
- `Assumptions.primeRate`: bank prime lending rate, used by debts configured with a `primeSpreadRate`; empty, none.
- `ProjectionEngine.FromPlanRequest.Subject.OfYear.year`: the year whose result is asked for.
- `ProjectionEngine.FromPlanRequest.Subject.OfTrust.trustId`: the trust whose result is asked for.
- `ProjectionEngine.FromPlanRequest.Subject.OfTrust.year`: the active trust year whose T3 request is asked for (the
  trust's first year in the plan when omitted).
