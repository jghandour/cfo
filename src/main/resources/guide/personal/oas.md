---
title: "OAS, GIS and the Allowance"
order: 3
operations:
  - personal-benefit-oas-estimate
  - personal-benefit-oas-agreements
  - personal-benefit-oas-estimate-years
---

### OAS and when it starts

Tick *OAS* for a person who'll receive it. When it starts is on Strategy, as CPP's: the month after an age, a date or a
retirement, from 65 to 70, {ref oas/{year}.json:deferralIncreasePerMonthRate as=plus-percent} a month deferred
({ref oas/{year}.json:deferralIncreasePerMonthRate scale=6000 as=plus-percent} at 70); empty starts it at 65.

### OAS years

Years lived in Canada after 18, as of 65 (up to 47; 40 or more is the full pension; none under 10), and under *And
months* the months past the whole years: the 10, 20 and 40 years count every month, the amount only whole years. Empty:
the full pension. With fewer than 40 and a start after 65, while you still live in Canada each month of delay counts as
another month of residence; the plan takes whichever pays more. Someone who won't be living here after 65 has a period
abroad they moved away in, below.

### Time outside Canada

Each period away from Canada, in order, from the day they leave to the day they're back (empty: they don't come back),
as one of two kinds, and where it's spent: the United States, or elsewhere (before October 1, 1997, the United States
agreement paid OAS abroad on the years it counts only in the United States). *Ceased to reside*: they stop living in
Canada. Their income tax is still worked as a Canadian resident's. Not covered: leaving Canada's tax (the departure tax
on their property, a non-resident's tax on Canadian pensions and benefits). With fewer than
{ref oas/{year}.json:minimumResidencyYearsAbroad} years in Canada after 18 when they leave, OAS stops
{ref oas/{year}.json:suspensionMonthsAfterLeaving} months after the end of that month until the month they return, and a
start while they're away pays nothing until then; months after 65 count as years in Canada only while living here. Their
GIS, and the Allowance of a spouse or survivor 60 to 64 who leaves, stop for each month abroad after six months outside
whatever the years; an Allowance first approved after they left needs 20 years too (the Allowance reads the first time
they leave). Someone not living here after 65 has one from the day they left, their 65th birthday at the latest (the
most OAS they could be paid: give the day if it was earlier). A period of this kind can be at any age, and every rule
that asks where they lived reads it (OAS, the GIS and the Allowance, the RRSP's and TFSA's rules, the child and sales
tax benefits); *OAS years* leave out the time one before 65 took. *Absent*: away while still living in Canada (a long
trip, a winter abroad). With fewer than {ref oas/{year}.json:minimumResidencyYearsAbroad} years in Canada after 18 when
they leave, OAS stops after {ref oas/{year}.json:suspensionMonthsAfterLeaving} months away in a row (the month they left
not counted) until the month they're back; a month it would stop in doesn't earn the
{ref oas/{year}.json:deferralIncreasePerMonthRate as=percent} for waiting.

### Periods abroad an agreement counts

Periods the United States credits under its social security agreement with Canada (its coverage), each with the country
and the days it ran, not already in the years in Canada. With fewer than 10 years in Canada (or 20 while living abroad),
they count toward those years; the pension is still worked out on the years in Canada alone, and needs at least a year
in Canada. Periods while living in Canada after 65 don't count twice. Only the agreement with the United States (each
quarter of coverage three months) is in. Service Canada's agreement benefit statement gives the periods.

### Months before 1952

For someone 18 before 1952: the months of their years in Canada lived before January 1, 1952. The agreement with the
United States counts residence in Canada, and its own coverage, only from then: toward the 10 and 20 years, for its year
in Canada, and for the amount of a pension only the agreement makes payable. Empty: none.

### On July 1, 1977

Someone who was already an OAS pensioner on July 1, 1977, or was then 25 or older and living in Canada (or had lived in
Canada after 18, or held a valid immigration visa), has the full pension from 65 without the 40 years: if they lived in
Canada for the 10 years just before the pension starts, or for the year just before it and, before those 10 years, were
in Canada after 18 at least three times as long as they were away during them. Abroad with under 20 years in Canada, the
agreement with the United States pays it as a partial pension on the years in Canada. Empty: none of these.

### Living in Canada since

The day they last came to live in Canada before 65, for the 10 years before the start. Empty: their years in Canada are
counted back from 65 (or from leaving, if they left first) over the time they lived here, any period they ceased to
reside in Canada before then skipped: the years before such a period count as lived here, the period itself as time
away.

### Months here before then

The months they were in Canada after 18 before that day (earlier stays and visits), for the three times their time away.
Empty: none.

### Recovery tax

The recovery tax is worked out from each year's income:
{ref tax/personal/{year}/federal.json:oasRecovery.rate as=percent} of net income over the threshold
({ref tax/personal/{year}/federal.json:oasRecovery.threshold as=dollars} in 2026), net income that includes the OAS
itself, up to the OAS, GIS and Allowance received that year. It is taken from the OAS first: a person's government
pensions show the OAS's part on its row (never more than the pension) and the rest as taken back from the GIS and the
Allowance.

### GIS

Added for anyone on OAS whose income (without OAS; a couple's combined) is low enough. Each July to June uses the income
of the calendar year before, so the plan pays none until July of its second year. A base part falls by half of income
and a top-up faster. It isn't taxable, though it's in net income (which the GST/HST credit and the child benefits read);
TFSA withdrawals don't count against it, dividends count grossed up less three times any dividend tax credit federal tax
couldn't use, and CPP and EI on pay come off. With a partial OAS pension the GIS can be higher by the OAS you don't get.
Ontario adds its provincial income supplement (up to
{ref benefits/gis-supplement/{year}/on.json:maximumMonthly as=dollars} a month from July 2026, less a quarter of your
income). The [GIS](../personal/gis.md) calculator works out a year of it.

### The Allowance

A spouse aged 60 to 64 of someone on OAS gets the Allowance on the couple's income (up to
{source "Service Canada, October to December 2026": $1,448.06} a month in late 2026), and a widow or widower aged 60 to
64 the Allowance for the Survivor (up to {source "Service Canada, October to December 2026": $1,726.18}), until 65, once
they've lived in Canada ten years since 18 (counted back from their OAS years at 65, as lived here in the plan). They
show under the person's government pensions.

### The OAS calculator

The **OAS** page under **Calculators** shows the pension at each start age from 65 to 70, the recovery tax at your other
income, and the break-even against 65. With under 40 years in Canada, while you still live here, the pension is the
greatest of: your years at 65 with the increase for the wait, 40 years with the increase from when you reach them, or
your years when you start without it. In nominal dollars its yearly amounts are the first calendar year paid in full,
each month at its quarter's amount, as the T4A(OAS) slip will show; in real dollars, twelve months at the starting
amount. From {ref oas/{year}.json:olderAge scale=1} the pension is {ref oas/{year}.json:olderIncreaseRate as=percent}
higher. The break-even compares total payments, before tax, with starting at 65.

## Fields

- `AgreementPeriod.country`: the country, named as the agreements' reference file names it; only the one agreement the
  engine models is accepted.
- `OasEstimateRequest.residencyMonthsBefore1952`: of the months of residence in Canada, those before January 1, 1952,
  which only the United States agreement leaves out of the residence it counts; none when empty.
- `OasEstimateRequest.inflationRate`: the yearly growth of prices where none are given, as a rate, for the nominal
  amounts and the nominal break-even.
- `OasEstimateRequest.otherNetIncome`: the yearly net income from other sources, to which the recovery tax adds the OAS
  itself; none when empty.
- `OasCalculator.OneStart.scheduleUntil`: the last month of the schedule of payments; none asked when empty.
