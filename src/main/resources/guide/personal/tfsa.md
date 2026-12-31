---
title: "TFSA"
order: 8
operations:
  - personal-registered-tfsa
  - personal-registered-tfsa-years
---

The **TFSA** page under **Calculators** works out one person's TFSA year as the RC243 return and its Schedule A do: the
room at the start of the year, the excess after each contribution and withdrawal, each month's highest excess and the
{ref registered/tfsa.json:rules.overContributionTax.perMonthRate as=percent} a month on it, and the unused room at the
year's end, with what the year's withdrawals give back next year.

- *Unused contribution room*: the unused TFSA contribution room at the end of last year, as your notice of assessment
  gives it; negative where last year ended with an excess.
- *Withdrawals last year*: last year's withdrawals (distributions), other than a transfer to another TFSA and a
  specified distribution: they're room again this year.
- *Resident in Canada in the year*: at any time in it. The year's dollar limit is room only then, and only from the year
  you turn {ref registered/tfsa.json:rules.minimumAge}.
- *Contributions* and *withdrawals*, each dated, and each of a *Kind*: a direct transfer between TFSAs (or to a spouse's
  on a breakdown) is a qualifying transfer, using no room; a survivor's designated contribution is exempt; a specified
  distribution (an advantage, non-qualified investment income) gives no room back.
- *Date of death*: no tax for a month after it.

Not covered: the TFSA's taxes a household's plan never has.

## Fields

- `TfsaCalculator.TfsaRequest.year`: the calendar year of the TFSA's return; the current year when empty.
- `TfsaCalculator.TfsaRequest.birthDate`: the holder's birth date, which gives the year they turn the minimum age and so
  when the dollar limit becomes room.
- `TfsaCalculator.TfsaRequest.residentInCanada`: whether the holder was resident in Canada at any time in the year; the
  year's dollar limit is room only then (s. 207.01(1)).
- `TfsaCalculator.TfsaRequest.dateOfDeath`: the holder's death, in the year; there is no tax for a month after it.
- `TfsaCalculator.TfsaRequest.Contribution.date`: the day of the contribution, in the year.
- `TfsaCalculator.TfsaRequest.Contribution.amount`: the amount contributed.
- `TfsaCalculator.TfsaRequest.Contribution.type`: regular (it uses room), a qualifying transfer (a direct transfer from
  another of the holder's TFSAs, or a spouse's on a breakdown) or exempt (a survivor's, designated within the rollover
  period).
- `TfsaCalculator.TfsaRequest.Distribution.date`: the day of the distribution (withdrawal), in the year.
- `TfsaCalculator.TfsaRequest.Distribution.amount`: the amount withdrawn.
- `TfsaCalculator.TfsaRequest.Distribution.type`: regular (it reduces the excess and comes back as room next year), a
  qualifying transfer (a direct transfer to another TFSA) or specified (an advantage, non-qualified investment income
  and the like).
- `InflationIndexRequest.base`: the year the index is 1: the last year of published figures, after which `rate` and
  `rates` grow it.
- `InflationIndexRequest.rate`: the yearly growth of the prices (or wages) the figures follow past their published
  years, for every year without a rate of its own.
- `InflationIndexRequest.rates`: the years with a growth of their own over the year before (a path's), taking the place
  of `rate` in those years.
