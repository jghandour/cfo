---
title: "Dates and events"
order: 3
---

A start or an end (and a corporation's close, a freeze, the years gains are realized) is *A date*, or an event in its
place, chosen from the same list in a row's details: a person turning an age (with the age beside it), the youngest
dependant turning an age (the day the last of them reaches it, e.g. when all are 18; offered once the plan has a
dependant), a person's retirement, CPP or OAS start (its first payment) or death, the first or last death of a couple,
an RRSP's or LIRA's conversion (December 31 of the year it converts in), or a corporation's closing; and *January after*
beside an event makes it January 1 of the year after (a pension starting the January after a retirement). It then
follows the plan: change a retirement date or a life expectancy and what starts or ends with it moves too, and the grid
shows the event (e.g. *Alex turns 65*).

- What starts at an event starts on its day; what ends at it ends the day before, so a row ending at an event and its
  copy starting at it (*Duplicate*) meet with no gap.
- A death or a closing is a last day: what ends at it ends that day, and what starts at it starts the next.
- An event the plan doesn't reach (a corporation that never closes) ends nothing early and starts nothing.
- Expenses, transfers, incomes, running costs and declared dividends take both a start and an end, a corporation's
  business income an end; a single payment takes a start (the day it's paid).
- A range of years (an income target, realized gains) applies in each year whose year end (December 31 for the
  household, or a corporation's `taxYearEnd`) falls between its from and until.

## Fields

- `PlanDate.Date.date`: the day itself.
- `PlanDate.Age.age`: the age the person turns; the day is their birthday that year.
- `PlanDate.YoungestDependantAge.age`: the age the youngest dependant turns: the day the last of them reaches it.
- `PlanDate.PensionStart.pension`: which pension, CPP or OAS, whose start the date follows: its first payment's month.
