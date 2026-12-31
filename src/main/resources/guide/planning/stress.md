---
title: "Stress cases"
order: 26
operations:
  - simulations-stress
  - simulations-stress-presets
  - simulations-stress-project
  - simulations-stress-compare
---

The **Stress Test** view runs your plan again under a few bad or long futures and compares each against your baseline:
whether it still pays for everything (or from when it falls short) and what goes to heirs. A crash at retirement
(returns 30, then 15 per cent below expected, then as expected with no rebound), the same crash now, a lost decade from
retirement (4 per cent below for ten years), ten years of
{ref planning/stress-cases.json:presets.HIGH_INFLATION.path[0].inflationRate as=percent} inflation, both together
(stagflation), everyone living to 100, and each of you dying five years after retiring. Markets fall for everything at
once, your home included; cash keeps its rate. They're modelled on 2008, 2000-2009 and Canada's 1974-1982, and milder
than each. *History* is history itself: every year since 1928 in a run of its own, US stock returns (the S&P 500 with
dividends; no free Canadian series goes back that far) and Canadian inflation as they came from that year, played from
your retirement. Each year counts as how far it was above or below the history's own average, applied to your plan's
return and inflation, so the whole history averages out to your assumptions; after 2025 your assumptions carry on. Its
row says how many start years ran short and which, and shows the worst one (short by the most, or leaving the least, in
real dollars). Each case is a projection of its own (History is 98). One is a change of law, not of markets: *Gains at
two-thirds*, the 2024 federal proposal (withdrawn): capital gains included at two-thirds from the plan's second year,
the first {ref planning/stress-cases.json:presets.CAPITAL_GAINS_TWO_THIRDS.changes[0].lowerRateUpTo as=dollars} of each
person's year's net gains at one-half, a corporation's all at two-thirds, losses carried from other years used at the
new rate. In the optimization API, `stressCases` holds the stress cases a plan must pass.

Stress cases run manually when you click **Run stress cases** on the **Stress Test** view (editing the plan clears the
previous stress results until you run them again). Tick or clear presets before running; when all presets are selected,
any custom `stressCases` saved in the plan file run with them.

Custom cases in `stressCases` (in the plan file or API) extend the presets: a *market* path runs from your retirement
(the first one; the start for a plan already retired), from the start, or from a date or an event (a retirement, a
birthday, a death, or the January after one), in stretches of years, each at its own inflation and return over what each
investment is expected to earn, compounded with it ({example "excess return": −30%} takes a fund expected at
{example "expected return": 6%} to {example "1.06 × 0.70 − 1": −25.8%}; either left empty is as assumed), then your
assumptions again. *Historical* plays history from the same choice of starts. A *longer life* has someone, or everyone,
planned to die younger live to an age. An *early death* has someone, or each of you in a run of your own, die some years
after retiring (after the start, if already retired), never later than planned. A case that changes nothing in your plan
(a longer life to an age no one is planned to die before, an early death no earlier than planned) says so, its outcome
the plan's own. A stress request takes at most 20 cases, each *Historical* one being about a hundred runs.

## Fields

- `StressEngine.ProjectRequest.stressCase`: the single stress case to project in full.
- `StressEngine.ProjectRequest.startYear`: which historical start year to project when the case is historical; empty
  otherwise.
- `PresetCase.preset`: the named stress case to run (a crash at retirement or now, a lost decade, high inflation,
  stagflation, the historical markets, longevity, early death, or the 2024 capital gains inclusion proposal).
- `EarlyDeathCase.yearsAfterRetirement`: the years after retirement each taxpayer is made to die, in a run of their own;
  one planned to die sooner keeps their own age.
- `LongerLifeCase.age`: the age each taxpayer is made to live to; one planned to die younger lives to it.
- `HistoricalCase.from`: when the history's path starts in the plan (the start, the first retirement, or a date or an
  event); each start year of the market history is a run of its own unless `startYear` is given.
- `HistoricalCase.startYear`: a single historical start year to replay; empty runs every start year in the market
  history.
- `MarketCase.from`: when the stretched market starts: the start, the first retirement (the start for a plan already
  retired), or a date or an event.
- `MarketCase.Stretch.years`: how many years the stretch lasts.
- `MarketCase.Stretch.inflationRate`: the inflation rate during the stretch; empty, the plan's.
- `MarketCase.Stretch.excessReturnRate`: the return over each investment's expected return during the stretch: -0.30
  takes a fund expected at {example 6%} to {example -25.8%}; empty, none.
- `CapitalGainsInclusionChange.yearsAfterStart`: the years after the start the new inclusion rate takes effect.
- `CapitalGainsInclusionChange.rate`: the share of a capital gain included in income from then on (0 to 1).
- `CapitalGainsInclusionChange.lowerRate`: the inclusion rate of the lower tier, up to the amount below; empty, no lower
  tier.
- `CapitalGainsInclusionChange.lowerRateUpTo`: the yearly gains up to which the lower rate applies; empty, no lower
  tier.
