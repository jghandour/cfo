---
title: "How amounts grow"
order: 2
---

An amount entered in start-date dollars changes from year to year by its *Grows*:

- *With inflation*: the plan's inflation.
- *With wages*: the wage growth, as average wages and the CPP maximum grow (a salary that keeps up with the market).
- *With shelter costs*: rent, property tax and home insurance, at the shelter rate.
- *None*: the same nominal amount every year (a fixed mortgage payment, a salary without raises).
- *Its own rate*: e.g. healthcare at {example 4%}.

Expenses, transfers and a corporation's running costs grow with inflation unless you say otherwise; incomes, a
corporation's business income and its declared dividends stay the same unless you say otherwise.

## Fields

- `Growth.OwnRate.rate`: the amount's own nominal yearly growth rate (-0.1 to 0.2), in place of the plan's.
- `PlanAmount.Fixed.value`: a fixed amount, in start-date dollars, grown as its growth says.
- `PlanAmount.FederalBracket.bracket`: the federal bracket whose top the amount follows, counted from 1: where the
  federal rate rises.
- `PlanAmount.ProvincialBracket.bracket`: the province's bracket whose top the amount follows, counted from 1: where the
  province's rate rises.
- `PlanAmount.CesgMaximum.catchUp`: whether to include unused basic CESG carry-forward room (up to twice the annual
  limit per eligible beneficiary); false contributes only the current year's regular annual basic CESG ceiling.
