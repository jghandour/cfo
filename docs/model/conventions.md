# Conventions

## Solved amounts

- What the engine solves for (a fill's withdrawal, the last year's tax, the corporations' rounds, the pension split) it
  solves to the cent, and a wind-up's payout exactly, to the cent (`Measure.NO_CHANGE`: s. 129(1)(a) fixes the refund it
  brings, docs/model/corporate-tax.md), each within a limit (`common.solver`: a fill 30 steps, the last year's tax 100
  rounds, the corporations 100, a wind-up 100, the split 400 couple filings a convex piece and 2,000 a fallback piece).
  One but a wind-up that runs out within a dollar has settled: what's left is a few cents' jump in what it solves for
  (taxable income where the dividends' mix shifts between people), worth cents of tax. One that runs out further off (a
  wind-up, with any change left) keeps its last answer and warns (`<SOLVER>_NOT_SETTLED`, its amount how far it still
  was). A payment that didn't settle (the last year's tax, the corporations' rounds, a wind-up, the refund a corporation
  keeps at a death) leaves the books approximate, and an optimization ranks the run below every settled one; a fill or
  the split short of its target (a fill drawing beside a jump in taxable income it can't land on) leaves every amount
  booked as the rules say, so the run still counts. Each calculator returns its own in `warnings`, and the projection's
  warnings (and a search's outcome) take those of every calculation it reads: the personal tax calculator's of the
  filings its carry-backs read (child care's elections, a dying person's lost gifts), the shares at death calculator's
  of the shares at each death (the refund kept, the line 100 searches, the returns and wind-ups it filed).
- A wind-up's payout where the dividend refund, written in whole dollars, leaves several payouts that are each all the
  corporation has: one keeping the capital dividend elected (s. 83(2)) whole first, so a valid election is never cut
  below what's elected, or refused, for a refund dollar's rounding; then the largest, the most to the holders: a
  subsidiary's larger payout is kept where the corporations it's wound up into that pay out (through one distributing
  all it has to its parent on the winding-up, its parent's) pay no less, each judged by what it pays its holders and
  repays of its debts on its winding-up: its payout, and where it can't repay them all (its payout then nil whatever the
  subsidiary pays), what it's short of them (the coordinator, 2026-12-03). A wind-up's only debt is its cash below nil,
  one net figure with no creditors of its own or their priority: a pipeline's note, which NewCo repays before
  distributing anything, put there as NewCo's cash, or a request's cash given below nil. Where the payout the rounds
  settle on cuts the election, the rounds are also run from the least payout keeping it whole and from one to three
  dollars more (a refund line turning its dollar just past it can make one of them pay itself out). Details:
  docs/model/corporate-tax.md.

## Dates and the calendar

- Age in a year = year − birth year. A person is alive through the calendar year they reach their life expectancy and
  dies at its end.
- **Taxation years**: an individual's and an inter vivos trust's taxation year is the calendar year (ITA s. 249(1)(b),
  (c)); a graduated rate estate's is its own 12-month year (`taxYearEnd`, s. 249(1)(b)). A corporation's taxation year
  is its fiscal period (`taxYearEnd`, defaulting to December 31; s. 249(1)(a)), running from the day after its prior
  year end to its `taxYearEnd` (or an earlier closing or wind-up day) and reported in the calendar year it ends in (s.
  249(1.1); a second taxation year ending in the same calendar year is nested in `CorporateYear.earlierYear`).
- Every flow has its real date: pays, bills, CPP and OAS on Service Canada's payment dates, tax on CRA's (instalments on
  their days, the balance on the next year's balance-due day); in the projection's last year each person's balance is
  settled on December 31. Accounts grow daily between dates, at (1+r)^(days / days in year). The first year is prorated
  from the start date.
- A time limit that expires on a holiday runs to the next day that isn't one (federal law: Interpretation Act s. 26; a
  province's, its own rule, Ontario's Legislation Act, 2006 s. 89(1)): every calculator dates its time limits through
  `common.TimeLimits`, by the jurisdiction whose Act sets the limit, each province's holidays from its own config. Where
  the law also runs a limit past a day the place for doing the thing is closed (Ontario's s. 89(2)), the province's code
  gives `TimeLimits` the days of the week the place is closed, from its reference data (Ontario's Estate Information
  Return, docs/model/probate.md).
- A federal time limit runs past the federal holidays alone, not a province's own. The Interpretation Act s. 35(1)
  "holiday" adds, "in any province", only "any day appointed by proclamation of the lieutenant governor of the province
  to be observed as a public holiday" (or a day of prayer, mourning, rejoicing or thanksgiving) "and any day that is a
  non-juridical day by virtue of an Act of the legislature of the province" ((a)). Ontario's Legislation Act, 2006 s. 88
  makes its days "holidays" for the definition in s. 87, which applies to Ontario's Acts and regulations (s. 46), and
  their effect is that "time limits that would otherwise expire on a holiday are extended" (s. 89(1)): nothing in them
  makes a day one on which juridical acts can't be done, so Family Day, Boxing Day and the rest of s. 88's days that
  aren't s. 35(1)'s own (Thanksgiving is) don't move a PD7A remittance, an HST return or instalment, or a T2 or T1 day.
  Family Day is set by the Act (s. 88(2) 2.1), not by proclamation. A day the lieutenant governor proclaims a public
  holiday (s. 88(2) 12) would count under (a); none is standing, so none is in the data.
- A municipality's civic holiday is a federal holiday in that municipality: (b) takes "in any city, town, municipality
  or other organized district, any day appointed to be observed as a civic holiday by resolution of the council" (the
  August Civic Holiday where a council appoints it). Not covered: docs/model/README.md, Scope (a municipality's civic
  holiday, a day the lieutenant governor proclaims).
- One born February 29 reaches an age, in a common year, on February 28 (java.time's `plusYears`), for CPP, OAS, the GIS
  and the Allowance alike, and for the payroll calculator's CPP months: 18 in a common year, its pay contributes from
  March; 70, through February. The federal Interpretation Act s. 30 deems an age attained at "the commencement of the
  anniversary ... of the day of that person's birth" without naming that anniversary in a common year. Its s. 37(1)
  makes a year "any period of twelve consecutive months", and s. 28(c), counting months after a day, ends them "if that
  month has no day with that number, the last day of that month": a year after February 29 ends on February 28. Two
  provinces' Acts say so outright for their own enactments (Ontario's Legislation Act, 2006 s. 89(7): "falls on February
  28, except in a leap year"; Newfoundland and Labrador's Age of Majority Act s. 3(2): "the last day of the month of
  February"); neither governs a federal Act. CPP Act s. 2(2) then deems the age reached the beginning of March. ESDC
  publishes no practice of its own that was found. This is a reading, not a convention: s. 30 itself doesn't name the
  day, so February 28 is taken by analogy with s. 28(c), which governs periods of months, not ages; the other reading,
  March 1 (the day after the anniversary that has no date), would move a February 29 birthday's CPP months by one.

## Published and projected years, and indexing

- A year before a calculator's first stored table is refused, and nothing is estimated back: the law fixes that year's
  figures, and the engine neither stores them nor works them back from a later table by inflation. The shared constraint
  `FromFirstStoredYear` on each calculator's request (`YearsRead`: the years it makes the calculator read) asks the
  calculator which tables it read for the year (`Calculator.tablesUsed`) and refuses one it would only estimate from a
  later first table, naming that year (the corporate tax's: "must be 2026 or later: no earlier year's figures are
  stored"; the personal tax, estate income tax and payroll's CPP and EI store 2025 too), on the field that gives it. The
  first year is the tables', never a constant. It applies to the personal tax, payroll (CPP, EI and withholding), the
  GIS (the calendar year of the month or year asked, all twelve months of it; the July before it that a payment period
  reaches back to is the table's own earlier quarters), sales tax credits and child benefits (a benefit year; July
  2025's is stored, so a plan starting in 2026 has its first half), LIF requests, corporate tax, passive income, estate
  income tax and shares at death, and a plan's `startDate` (the latest first year of every calculator the projection
  uses). HST (its tables are stored from 2025) and probate (undated, no year) read no year before their first. The CPP
  keeps its history (the YMPE from 1966, the index ratios from 1969) and its refusal before 1975; the TFSA limits and
  the RRIF minimum factors are stored for every year they cover; the RRSP's dollar limits are stored from 2015's, and an
  earlier year is refused by the RRSP request's own rule (`ValidRrspDates`: its limits' file has no year of its own for
  the shared constraint to read).
- A pension first paid before the first stored year is not refused (the OAS estimate): it is worked from the Act's terms
  (the residence, the deferral, the agreements in force on its approval), and its response shows the months from the
  first month the OAS has a pension published for (July 2025, reference/oas, earlierQuarters) on, the first full year
  being the first stored year's: the earlier months and years, and the months of the schedule before it, are left out,
  never estimated, and a break-even against 65 counts the payments from the first month shown
  (`DefaultOasCalculator.shownFrom`).
- Prices, wages, shelter and government indexing, each its own rate (`assumptions`): inflation measures real dollars and
  grows what grows with it; government indexing (default inflation, as the statutes index) grows tax amounts, benefits
  and their thresholds, pensions in pay and the TFSA limit; wage growth (default inflation + 1%, the FP Canada/IFP
  projection assumption guidelines') grows the YMPE, YAMPE, EI maximum, RRSP dollar limit, a CPP estimate until it
  starts, and a salary growing with wages; shelter costs (default inflation + 1%, the guidelines' primary residence
  appreciation and rents) grow a principal residence without its own rate and an expense growing with shelter. A
  simulation's path keeps each its spread over the path's inflation. Reference values beyond their published year grow
  with whichever applies, unless marked not indexed, year by year as the statutes do: each year from last year's amount
  before rounding, then rounded for use (each file's `indexing`). Personal tax amounts (federal and Ontario) take the
  year's ratio to three decimals and round to the dollar (ITA s. 117.1); the YMPE and EI maximum round down to $100 and
  the YAMPE is 1.14 × the YMPE, also down to $100 (CPP s. 18, 18.1; EI Act s. 4); the RRSP dollar limit is the last
  published year's money purchase limit before rounding (2009's $22,000 × the average wage ratio, worked from the stored
  wage measure) × the wage ratio since, to the nearest $10, never below the year before's (ITA s. 147.1(1)). A year's
  wage growth is its own average wage's for both: the YMPE of Y and the money purchase limit of Y (the RRSP dollar limit
  of Y + 1) grow by the index's growth in Y (a convention, docs/model/rrsp.md).
- Which amount the next year is indexed from is each table's statute's, table by table (each in its calculator's file):
  where it is the amount before rounding, the chain starts from the published year's unrounded amount, never from the
  published one, which is only that amount rounded. Before rounding: the personal tax amounts (ITA s. 117.1(1)(a), "the
  amount that would, but for subsection (3), be the amount to be used ... for the preceding taxation year"; the Taxation
  Act, 2007 s. 23(2) A, "the amount that would have been used for the preceding taxation year if it had not been rounded
  to a whole dollar"), the TFSA dollar limit (s. 207.01(1), "$5,000 adjusted for each year after 2009 in the manner set
  out in section 117.1", then rounded to $500), the sales tax credits' and child benefits' amounts (s. 117.1, 122.61(5),
  s. 23(3.3), (3.5)), the YMPE (CPP s. 18(1)(c), "calculated without reference to subsections (2) and (3)"), EI's
  maximum insurable earnings (EI Act s. 4(3), "before rounding down under that subsection") and the Employer Health Tax
  exemption (EHT Act s. 2.1.1(1) X, "if it was not rounded"). From the amount as rounded: the OAS pension and the GIS's
  and Allowances' amounts (OAS Act s. 7(2)(a), "the amount of the pension that might have been paid", each product
  rounded to the cent by Regulations s. 8(1)) and GAINS (Ontario's Guaranteed Annual Income Act s. 1.1(3) C, "the
  maximum increment payable for a month", rounded up by (4)). Not a chain: the YAMPE (CPP s. 18.1(1)(b), 1.14 × the
  year's YMPE, the rounded one) and the money purchase limit (s. 147.1(1) (o)(i): 2009's $22,000 × the average wage
  ratio since 2009, rounded once, so the next year's needs that product before rounding, not the published limit). Not
  indexed: the corporate amounts, probate, the RRIF and LIF factors and the LIF's rates.
- The engine gives the amounts before rounding where a file holds them (`unrounded`, the personal tax files' among them,
  `ympeBeforeRounding`, `maxInsurableEarningsBeforeRounding`, the TFSA's `indexedLimit`, the EHT's own chain, the money
  purchase limit's product from registered/rrsp.json's `wageMeasure`); the OAS recovery threshold
  (`oasRecovery.threshold`) chains from s. 180.2's `$50,000` of 1989 (docs/model/personal-tax.md, Indexing and years);
  the medical expense threshold is chained from s. 118.2(1)'s $1,813 of 2004 like the rest. Every factor of s. 117.1 and
  s. 23 can be worked from the stored CPI (src/test/resources/forms/statcan-cpi-canada-2026-10.txt and
  statcan-cpi-ontario-2026-10.txt: Canada's from 1985, Ontario's from 2007), each factor the two 12-month averages to
  September 30, to the thousandth, over each other, less one, to the thousandth (s. 117.1(1)(b)(ii), (4); s. 23(3),
  (5)); the personal tax files' `unrounded` chains hold their results (docs/model/personal-tax.md, Indexing and years).
  OAS and GIS amounts are indexed by quarter (docs/model/oas.md and gis.md, Indexing and years). A CPP pension in pay,
  and the survivor's flat rate, follow the Pension Index, which never falls (CPP s. 43(2)); the YMPE never falls below
  last year's (CPP s. 18(3)), while the next year's is indexed from last year's "calculated without reference to
  subsections (2) and (3)" (s. 18(1)(c)), which falls with wages. A TFSA limit after the published years is its
  unrounded indexed amount, grown the same way as the tax amounts, rounded to $500 (s. 207.01(1)).

## Nominal and real

- The law's figures are nominal, the dollars of the year they're for: what the law fixes in dollars (a threshold, a
  benefit's amount, a bracket) is applied in the year's nominal dollars and the result then deflated to real ones
  (`startDate`'s, by the plan's prices), never worked in real ones. Which amounts come both ways, and how a plan's
  amounts grow: docs/api.md, Responses (nominal and real).

## Splitting an amount at the cent

- Where an amount is split among holders (persons, accounts, corporations, classes, beneficiaries) and the law doesn't
  say who takes a cent left over, the split is by the largest remainder (`Money.sharedAmong`): each part its share (a
  working figure, ten decimals, as a pro rata is) floored to the cent, then the cents left one each to the parts the
  floor cut most, a tie (equal to ten decimals) to the holder with the larger weight (shares, units, contribution,
  value; signed parts by magnitude), between equal weights to the one first in the plan's own list (in a calculator, its
  request's list, which the projection fills in the plan's order), never by an id (an id means nothing); the shared
  helpers (`Money.sharedAmong`, `sharedByShares`, `sharedByExactShares`, `atTheCent`, `TradingRule.shared`,
  `WindUpPaidOut.parts`) take their holders in that order, every caller passing the plan's or the request's. A part no
  holder takes (what shares adding up to less than one leave) takes its cents as a holder would, a tie after every
  holder (`sharedByShares` by rates; `sharedByExactShares` by exact shares, the path a holding's shares of the issued
  shares take, so a part exactly half a cent from the cent is a tie). Where the parts are themselves signed working
  figures that add up to the whole (`Money.atTheCent` keyed), each is floored to the cent (toward minus infinity) and
  the cents their sum at the cent, half up, leaves go one each to the parts the floor cut most, a tie as above, so a
  loss stays a loss. Where the parts are amounts' exact shares (`Money.atTheCent(amounts, shares)`, each share a
  `Ratio`), the same is worked exactly: each part floored, the cents the exact sum at the cent (half up) leaves one each
  to the parts the floor cut most, a cut equal exactly (not to ten decimals) to the part of the larger magnitude, then
  the first in the request's list, so no part a hair from a cent is floored the wrong way. The parts add up to the
  whole, each is within a cent of its share, and the order the holders are listed in changes none. Where the order is
  time (instalments, monthly payments, the days a payment is spread over), each part is the share so far at the cent,
  half up, less the parts before (a running total, `Money.sharedAtTheCent`). Where the law or a form fixes how a part is
  figured (each slip's own amount, half up, the parts not required to add up; one holder's figure the law defines) the
  law's figure stands. Capital property's superficial loss is split this way (docs/model/capital-property.md, Rounding).
  A wind-up's payout to its holders is written as its slips write it: what each class is paid, at the cent among the
  classes; each holder's part of it at the cent among every holder the request lists of the class (its shareholders and
  other shareholders) by their shares of its issued, the shares no one listed holds the rest's (one split for every
  class, shares paid alike or not): a tie among the listed holders, shareholders and other shareholders alike, goes to
  the larger shares, then the first in the request (its shareholders, then its other shareholders); only the shares no
  one listed lose every tie, in what each is paid and in its part of the excess. Distributed on the winding-up under s.
  88(1) (no dividend), the parent's money is what's distributed on its shares of each class, split the same way
  (`WindUpYear.paidTo`). s. 84(2) deems the excess of what the class is paid over the paid-up capital it reduces a
  dividend on the class, and each holder to have received "that proportion of the amount of the excess that the number
  of the shares of that class held by the person immediately before that time is of the number of the issued shares of
  that class outstanding immediately before that time": the excess split the same way, each holder's part at most what
  it's paid (`Money.atTheCentWithin`: the floors held to it, the cents left going in the largest remainder's order to
  the parts below it, so the two splits, made by the same shares, never leave a holder a dividend past what it's paid);
  its paid-up capital returned is what it's paid less its dividend, never below nil, so every line adds up to the
  class's. Each kind of dividend (each its own dividend, s. 83(2), 88(2)(b)(i), 89(14)) is shared among the holders by
  their dividends the same way, the capital dividend first, each holder's at most its dividend, then the eligible at
  most what that leaves, the non-eligible the rest, so each holder's kinds add up to its dividend
  (`WindUpPaidOut.kindsWithin`). Where a class's shares aren't given (a fixed claim on a wind-up without share classes;
  given, the claim names its class, `fixedClaims[].shareClassId`), each holder's dividend is what it's paid less its own
  paid-up capital given, else its value's share of the excess (s. 84(2) deems each holder's dividend, "that proportion
  of the amount of the excess"; no holder's paid-up capital is a figure of its own), at the cent by the largest
  remainder within its value, as a class's shares take theirs; its paid-up capital returned the rest of its value (s. 54
  "proceeds of disposition" (j)); each kind within its dividend by its share of the whole's dividends
  (`WindUpPaidOut.kindsWithin`), so its lines add up to what it's paid. Its gain from those figures. On a half cent the
  tie's cent is its dividend's.

## Ties between elections

- Where an optimizing calculator's policy chooses between elections that leave the objective tied (equal tax or equal
  amount to the heirs), the tie goes to the fewest elections: leaving a claim already made standing where one is, then
  the plan's order. For shares at death's ways out, that order is double tax (no election), then loss carry-back (s.
  164(6)), then the 50% solution (s. 164(6) and s. 83(2)), then the post-mortem pipeline (`SharesAtDeath.Way`).

## A form's precision

- The Acts round none of the amounts a return carries; they require it "in prescribed form" (ITA s. 150(1)), the form
  the Minister's (s. 248(1) "prescribed" (a)). So the form gives each line's precision and the order in which lines are
  written, and the Act its formula. Each line is written at its precision (a dollar field in dollars, a cent field at
  the cent, half up), and the next line reads the written figure. Where the form's formula differs from the Act's other
  than by rounding (a floor the Act doesn't have, a netting it does), the line keeps the form's number and the Act's
  formula, and the calculator's docs/model/ file names it. A figure no line shows is a working figure (`WorkingMoney`),
  unrounded until the line that writes it; a fraction the Act gives as a fraction (38 1/3%, 100/28) is worked as one. A
  balance that is no line but is reported at the cent (the capital dividend account, an instalment base) is written at
  the cent, half up, where it's reported, and what reads it on a form reads it as written (T2054 line 2A from line 110).
  A calculator's model takes the same order.
- Where the law leaves a rounding order open, the form's own lines' order is taken, each line at the cent as the form
  writes it and a total their sum (docs/testing.md, A calculator, complete, item 11):
  - The salary and wages on which a base, and a first additional, contribution has been made (CPP Act ss. 15(1),
    15.1(1)) are T4 box 16 as Schedule 8 Part 3 leaves it, divided once by the two rates together (Part 5 line 20, ×
    16.80672), one figure for both. The Regulations deduct the two as one amount (CPP Regulations s. 5(2), (3): (A − B)
    × (C + D), rounded once) and say nowhere what part of it is on account of each (docs/model/payroll.md, Readings).
  - T1 line 22200 beside a salary (Schedule 8 Part 5 line 88): ITA s. 60(e) takes the first and second additional
    contributions whole, and no provision says how an employee's overpayment (Part 3 line 24) that pays the
    self-employed contributions moves the deduction. Lines 81 and 84 are written at the cent as the form has them (half
    lines 44 and 45, half up); lines 83 and 87, the other halves, are what's left of the whole (line 44 less line 71,
    less line 77; line 45 less line 84, less line 86, at least nil), so with no overpayment line 88 is s. 60(e)'s, and
    the overpayment is taken from the halves the form takes it from. With the overpayment paying everything, a line 45
    of $0.01 leaves $0.01 (line 84), not nil.

## Arm's length

- Not dealing at arm's length (ITA s. 251(1)) is one reading everywhere. Related persons are deemed not to deal at arm's
  length ((a)); individuals are related when connected by blood, marriage, common-law partnership or adoption (s.
  251(2)(a), (6)), read from the plan's relationships on the day the provision asks (`LifeEvents.isRelatedOn`; by year,
  `isRelated`). A taxpayer and a personal trust are deemed not to deal at arm's length where the taxpayer, or a person
  not dealing at arm's length with it, is beneficially interested in the trust ((b); s. 248(25)(a): a beneficiary,
  directly or through other trusts): the corporations' tests (s. 88(1), 112(3.01), 186(2)) apply it, with the persons
  related to the corporation, through the association calculator's `notAtArmsLengthPersons`
  (`DefaultAssociationCalculator`). Between persons neither related nor deemed it's a question of fact ((c)), which the
  plan answers from what it holds: a dependant in the plan lives on its taxpayers' support, so doesn't deal with them at
  arm's length (s. 74.5(5)(b)(i)'s designated person under 18: docs/model/trusts.md, `DesignatedPersons`); the plan's
  two taxpayers are unrelated only before a union or after one has ended, and are then taken to deal at arm's length,
  each with their own interests (s. 70(5.3)'s policy on the other: docs/model/shares-at-death.md). The two uses differ
  only in who they reach: a policy's insured is always a taxpayer, a designated minor always a dependant.
