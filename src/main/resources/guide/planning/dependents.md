---
title: "Dependants"
order: 5
---

Children (`type: CHILD`, the default) or parents and grandparents of a taxpayer (`type: PARENT_OR_GRANDPARENT`): name,
birth date, parent or descendant (`descendantIds`, empty: all taxpayers in the plan), optional `lifeExpectancy`, and
whether they have the disability tax credit or are infirm (whole-plan `infirm`, or dated with `infirmFrom` / `infirmTo`
— any overlap with a calendar year counts under "at any time in the year"). When a dependant has incomes or (for
children) eligible school tuition in a year while alive, they file a single-person return: their net income feeds into a
claimant's caregiver and eligible dependant credits; for children, unused current-year tuition up to
{source "ITA s. 118.81": $5,000} transfers to a living parent (T1 line 32400) with any remainder carried forward, and
full-time school spanning more than three calendar months in the year excludes them from the Canada workers benefit
unless they have an eligible dependant (ITA s. 122.7(1)). Their ages, accounts, flows, dividends, and returns show in
the results while alive (via per-dependant rollups and a dedicated dependant scope on **Results**), and they can be
shareholders.

### Parent or grandparent dependants

A parent or grandparent dependant (`type: PARENT_OR_GRANDPARENT`, at least 18 in the start year) qualifies for tax
credits (Canada caregiver amount, Ontario caregiver amount, disability transfer under s. 118.3(2), medical expenses
under s. 118.2, and the amount for an eligible dependant at any age under s. 118(1)(b)(ii)(D) when their descendant is
unmarried or lives apart at some time in the year). Child-only rules — school and tuition transfers, RESPs, child care
expenses, shared custody, Canada and Ontario child benefits, sales tax credits, and CPP children's or orphan's benefits
— do not apply to parents or grandparents. With `lifeExpectancy` set, they leave dependant claims, returns, and results
after that year.

### Full-time and part-time school

The months from 18 to 25 a child attends a school or university, full-time or part-time. A child under 18, or at school
then, gets a CPP children's benefit from a parent's CPP disability pension or post-retirement disability benefit (which
keeps paying it after the parent's pension turns into a retirement pension at 65), and an orphan's benefit after a
parent's death where the parent qualifies, one from each parent:
{source "ESDC, the 2026 CPP children's benefit": $307.81} a month in 2026, half for a part-time student. It's the
child's income; the plan doesn't route it to a child's return and instead pays it untaxed to the parent, after a death
to the surviving parent.

### Tax credits

Whoever may claim them with the higher net income does: their parents (or for a parent or grandparent, their
descendants), or either of you while you're a couple. Each child 18 or under raises the Ontario tax reduction; a
dependant with the disability credit transfers their disability amount (with a supplement under 18) and raises it again.
An infirm dependant gives the caregiver amount: federally the child amount under 18, and federally and in Ontario the
adult amount from 18, and raises the reduction again too (once, with the disability credit or without). A parent with no
spouse, or whose spouse died that year, claims the amount for an eligible dependant for one child 18 or under or infirm,
or for a parent or grandparent at any age (infirm or not): their basic personal amount (Ontario's spouse amount), in
place of an infirm adult dependant's caregiver amount where that's more. While you aren't a couple (before your union,
or after a separation), an infirm adult child of both of you, or a parent/grandparent claimed by both (`descendantIds`
empty or listing both), can't be shared at 18 or over: such a plan isn't calculated.

### Child benefits

A child under 18 brings the Canada child benefit (with the child disability benefit for one with the disability credit)
and the Ontario child benefit, paid monthly from the month after birth to their parent (the first listed who is alive)
and not taxed. Each benefit year runs July to June on the family's net income of the calendar year before, so a plan
starting this year shows them from July of next year. The [Child benefits](../personal/children.md) calculator works out
a year of them.

### Sales tax credits

Everyone gets the Canada Groceries and Essentials Benefit (the former GST/HST credit, quarterly) and the Ontario sales
tax credit (monthly, with the combined provincial benefit) their income allows, for you, your spouse and your children
under 19, on the same July-to-June years. The provincial energy and property tax credit isn't included.

### Results

When a plan includes dependants, **Results** displays a scope switcher at the top to move between *Household* and any
individual dependant (with *Overview*, *Years*, *Accounts*, and *Tax & Dividends* tabs covering owned accounts,
beneficiary RESPs, corporate shareholdings, age filters for *Under 18* and *18+ Adult*, and annual returns; see
[Results](../planning/results.md)). In the API response, `HouseholdYear.dependants` rolls up each dependant's yearly
owned-account balances (`cash`, `registered`, `nonRegistered`, `closing`), account flows (`deposits`, `withdrawals`,
`growth`, `accountIncome`), `dividends`, `trustDistributions` (`totalDistributions`), return `income`, and `tax`
alongside `dependantTaxes` and `dividends`, while `PlanTotals.dependants` summarizes plan-end closing balances and
cumulative lifetime flows.

## Fields

- `Dependant.type`: whether the dependant is a `CHILD` (default) or a `PARENT_OR_GRANDPARENT` of a taxpayer (ITA s.
  118(6)(b), s. 252(2)).
- `Dependant.descendantIds`: for a `PARENT_OR_GRANDPARENT` dependant, the taxpayers whose parent or grandparent they
  are; empty: all taxpayers in the plan. Must be empty for a child.
- `Dependant.birthDate`: their birth date; a child counts from the year they are born, which may be after the start, and
  a parent or grandparent must be at least 18 in the start year.
- `Dependant.lifeExpectancy`: optional age they are taken to live to (alive through that calendar year, at most 120);
  required when an omitted `lifeExpectancy` would let a dependant exceed age 120 before the plan ends.
- `Dependant.infirm`: they are infirm for every year of the plan: a claimant claims the caregiver amount for them. Leave
  unset when giving `infirmFrom` or `infirmTo`.
- `Dependant.infirmFrom`: the first day they rely on a claimant because of mental or physical infirmity (any calendar
  year overlapping `[infirmFrom, infirmTo]` counts under ITA s. 118(1)(d)).
- `Dependant.infirmTo`: the last day they rely on a claimant because of mental or physical infirmity; left out, no end.
- `Dependant.independentlyManagedCorporationIds`: the plan's corporations whose business and affairs they manage, while
  under 18, without a significant degree of a parent's influence (ITA s. 256(1.3)): their shares aren't counted as a
  parent's.
- `Dependant.SchoolAttendance.from`: the first month of a period they attend school (for a parent's CPP child's benefit
  as a dependent child).
- `Dependant.SchoolAttendance.to`: the last month of that period.
- `Dependant.SchoolAttendance.attendance`: whether they attend full-time or part-time in that period.
- `Dependant.SchoolAttendance.tuition`: eligible tuition fees for that period (ITA s. 118.5(1), T1 Schedule 11 line
  32000), allocated pro-rata across the calendar years the period spans.
