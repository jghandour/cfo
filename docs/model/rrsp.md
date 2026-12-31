# RRSP

## Scope

- Not covered: `src/main/resources/scope/personal-registered-rrsp.json`, the calculator's own exclusions (the Home
  Buyers' Plan's and Lifelong Learning Plan's conditions taken as given, a plan's registration and investments,
  transfers and refunds of premiums, the plan at a death, a PRPP's own rules, the excess before 1991); and
  docs/model/README.md, Scope (planned LLP withdrawals in the projection; planned HBP withdrawals are supported on a
  dated `HOME` purchase via `Property.Purchase.homeBuyersPlanWithdrawals`).

## Sources

- Income Tax Act ss. 146(1), (5), (8.3)-(8.7), 146.01, 146.02, 146.3(5.1)-(5.5), 147.1(1), 204.1-204.2; Income Tax
  Regulations ss. 103(4), (6)(d.1), 104(3), 104.1(1); HBP limit amending acts: S.C. 2009, c. 2, s. 52 ($25,000 after Jan
  27, 2009), S.C. 2019, c. 29, s. 27 ($35,000 after Mar 19, 2019), S.C. 2024, c. 17, s. 49 ($60,000 after Apr 16,
  2024) (stored in `src/test/resources/law/`).
- CRA Schedule 7 (5000-S7 E (25)), T1-OVP (T1-OVP E (25)), T4040 (Rev. 25), T4079 (Rev. 26), and CRA's HBP/LLP web pages
  (stored in `src/test/resources/forms/`). Deduction limit figures follow Schedule 7's lines.
- Reference data: `reference/registered/rrsp.json` (published limits and Statistics Canada average weekly earnings
  series v79311153 for 2009 and 2027).

## How it works

- **Deduction limit and claim (Schedule 7)**: Computes `A + B + R - C` (s. 146(1)), where `B` is `min(dollar limit, 18%
  of prior-year earned income) - prior-year PA`, floored at nil, and the limit itself is nil where the formula is below
  nil (s. 257). The deduction is the lesser of available contributions (including first 60 days of the next year, s.
  146(5)(a)) and `limit - employer PRPP contributions` (s. 146(5)(b)); a claim exceeding what is available takes all of
  it. Unused room carried forward is worked from its own formula, `A + B + R - (C + D)`, positive or negative, D being
  the deduction and employer PRPP contributions (s. 146(1) D), never from the floored limit. States next year's
  deduction limit as the notice of assessment does (unused room + next year's `B`, before next year's `R` and `C`),
  floored the same way.
- **1% monthly excess tax (T1-OVP, s. 204.2)**: Computes each month's cumulative excess over `A + B + R + C + D` (plus
  the pre-1995 transitional amount `E`, s. 204.2(1.5), up to $6,000 for someone 18 before 1995 with pre-February 27,
  1995 undeducted premiums `L`). Undeducted premiums include the year's contributions (first-60-day contributions from
  last year's return net of amounts deducted or designated there) and employer PRPP contributions; `D` is the qualifying
  group plan amount (s. 204.2(1.3), (1.31)). The unused room may be below nil (s. 146(1), "which can be positive or
  negative", after a net past service pension adjustment, say), but (1.1)(b) as a whole may not: s. 257 makes its
  negative total nil, and the same for (1.3)(b)'s excess with D nil and for G of (1.3)(a); only M of s. 204.2(1.5) stays
  unfloored, as its words say ("if ... section 257 did not apply to that formula"). Each month's `allowed` is T1-OVP's
  line 11 (A + B + R + C), shown below nil as the form allows. In a year of death (`dateOfDeath`), s. 204.1(2.1) taxes a
  cumulative excess held *at the end of the month*, with no estate continuation rule, so the month of death (including a
  death on the month's last day) and every later month have nil excess.
- **Spousal attribution (ss. 146(8.3)-(8.7), 146.3(5.1)-(5.5))**: Attributes withdrawals and RRIF payments above the
  RRIF minimum to the contributing spouse from their spousal premiums of the year and the two prior years, earliest
  first (s. 146(8.5)). Withdrawals and RRIF payments are processed together in date order. Attribution does not apply in
  the year the contributor dies, during `separateAndApartPeriods`, or while either spouse is a non-resident at the
  payment time (ss. 146(8.7)(b), 146.3(5.5)(b)); the calculator also reports `spousalAttributionPeriods`.
- **Lump-sum withholding (Reg. 103(4), (6)(d.1))**: Withholds on RRSP withdrawals and RRIF/LIF payments above the fund's
  annual minimum (processed in date order). For a successor annuitant's RRIF, amounts paid to the earlier annuitant in
  the year count toward the minimum for withholding (T4079) but not for spousal attribution (s. 146.3(5.1)(c)(i)).
- **Home Buyers' Plan and Lifelong Learning Plan (ss. 146.01, 146.02)**: Tracks participation periods, eligible
  withdrawals (excluded from income under s. 146(8), "other than excluded withdrawals", and from withholding under Regs.
  104(3) and 104.1(1)), repayment schedules, designated repayments (`homeBuyersPlanRepayment`,
  `lifelongLearningPlanRepayment`, Schedule 7 lines 24600/24620), shortfall inclusions (line 12900), and departure/death
  inclusions or spousal rollover elections.

## Readings

- **A negative deduction limit is nil**: s. 146(1) defines the RRSP deduction limit as "the amount determined by the
  formula A + B + R − C", without the words "which can be positive or negative" that the next definition, the unused
  RRSP deduction room, carries; so s. 257 ("if the amount ... would ... be a negative amount ... it shall be deemed to
  be nil") makes a negative result nil, and `limit` and the next year's `limit` are never below nil (unused room of
  −$0.02 with $0.02 of new room: a limit of nil, not −$0.02). The unused room keeps its own sign and carries forward
  from its own formula. Settled by two independent readers. Not taken: the limit as the bare sum, as Schedule 7's line
  11 and the T1-OVP (which "enter the amount in brackets") show it; those lines keep the form's name and the engine
  works out the Act's figure (docs/api.md, Shaped by the government's forms).

- **The excess is measured against (1.1)(b) at nil or more**: s. 204.2(1.1) is "the amount, if any, by which (a) the ...
  undeducted RRSP premiums ... exceeds (b) the amount determined by the formula A + B + R + C + D + E": a formula, so s.
  257 deems its negative result nil, and where the unused room (A) takes the total below nil the excess is the
  undeducted premiums whole (room −$5,000, $1,000 paid March 10: $1,000 a month from March, $100 of tax). A alone may be
  negative inside the formula; only the total is floored. The same holds for (1.3)(b), the excess "if the value of D ...
  were nil", and for G of (1.3)(a), (1.1)(b) with C, D and E nil (whose floor never changes D: F − (G − K) is capped by
  F either way). A group plan amount (D) is thus lost where the rest of the formula is below nil by more than it.
  Settled by two independent readers. Not taken: the total as it comes, as the T1-OVP's line 17 ("Line 6 minus line 11")
  takes line 11 in brackets; its line 19 floors line 11 plus line 18 as the Act does. The lines keep the form's names
  and the engine works out the Act's figure.

- **An HBP withdrawal for a home owned more than 30 days before is withheld on**: Reg. 104(3) frees a payment from
  withholding where the annuitant "has certified in prescribed form" seven things, (c) among them: "the home has not
  been previously owned by the annuitant, the annuitant's spouse or common-law partner". (c)'s words draw no line at 30
  days: read as owned before the certificate, they would withhold on a home acquired a day before, which "regular
  eligible amount" (d) makes eligible; read as owned before this acquisition, they would withhold on none. The
  certificate is the one given "in prescribed form", and the prescribed form, T1036, asks (c) as question 5, "owned the
  qualifying home more than 30 days before receiving this withdrawal", (d)'s own line: a withdrawal for a home acquired
  more than 30 days before it can't be certified, so it is withheld on as a lump sum (it is income, failing (d)); one
  acquired within the 30 days can, and nothing is withheld. Settled by two independent readers.

- **An LLP withdrawal in the year of the person's death needn't stay enrolled**: s. 146.02(1) "eligible amount" (h)
  applies "except where the individual dies after the particular time and before April of the following year". The
  request's death is in the year and no withdrawal is after it, so (h) isn't asked of any withdrawal of a year with a
  death, one on the day of the death included (received by the person, so before it).

- **Claim cap and spousal attribution**: A deduction claimed above available room/contributions takes all available (s.
  146(5)). Withdrawal `income` (line 12900) and RRIF `income` include the attributed portion as required by ss. 146(8)
  and 146.3(5), with `attributedToSpouse` reported alongside (included by the contributor under ss. 146(8.3)/146.3(5.1)
  and deducted by the annuitant under ss. 146(8.6)(b)/146.3(5.4)(b)). Eligible HBP/LLP amounts and excluded withdrawals
  are not income and are never attributed.

- **HBP participation periods and January deeming**: Every eligible amount of an HBP period falls in one calendar year
  (balance must be nil at year start, "regular eligible amount" (i)), with completion date October 1 of the next year
  (unless deemed under s. 146.01(7)(c)/(d) on a spouse's death). Under s. 146.01(2)(d), a January withdrawal failing
  only (i) is deemed received at the end of the prior year if the period began in that year (`participationPeriodStart`)
  and the combined withdrawals fit that year's limit (reported on this year's T4RSP box 27 / line 24700). A nil HBP/LLP
  withdrawal is refused.

- **HBP annual limit across dates**: "Regular eligible amount" (h) and "supplemental eligible amount" (g) count all
  eligible amounts in the calendar year (before or after, including amounts deemed at a spouse's death, s. 146.01(7)(b))
  against the limit on the withdrawal's own date ($25,000 / $35,000 / $60,000). Because withdrawals can mutually affect
  eligibility, the calculator applies them in date order, dropping any whose date limit is exceeded by the running total
  and repeating until stable.

- **HBP and LLP repayment schedules**: Minimum repayment is `(A - B - C) / (15 - D)` for HBP (s. 146.01(4)) and
  `(A - B - C) / (10 - D)` for LLP (s. 146.02(4)); shortfall income is that minus `E`, floored at nil. For HBP
  completion dates in 2023-2029, temporary relief (s. 146.01(4.1)-(4.2)) defers the first repayment year to the fourth
  calendar year after completion (`A` is nil in earlier years, death/departure years, and completion year; prior
  designations count in `E` for the first repayment year). LLP repayment begins in year 3, 4, or 5 if the designated
  person is not a qualifying student for 3 months in both that year and the prior year, else year 6; withdrawals stop
  once repayment begins or after January of year 5.

- **Designations, excluded-withdrawal repayments, and 90-day rule**: Designated repayments (own plan only, not spousal;
  excess over balance cut from latest payments first) and repayments of excluded withdrawals
  (`excludedWithdrawalRepayment`) are not "premiums" (s. 146(1)), so they are excluded from Schedule 7 line 10,
  deductions, and T1-OVP `I(a)` from the payment date. Premiums withdrawn within 90 days (`withdrawnWithin90Days`, s.
  146(5)(a)(iv.1)) are also excluded from `I(a)` (designations draw from non-90-day amounts first so nothing is
  double-subtracted). HBP/LLP income inclusions (ss. 146.01(4)-(6), 146.02(4)-(6)) reduce `J(a)(ii)` from the year's
  start. First-60-day payments from last year's return exclude `designatedLastYear` from `I`, and
  undeducted/undesignated portions may be designated this year.

- **HBP principal residence, acquisition, and withholding**: A rental property (`principalPlaceOfResidence` false) is
  neither an eligible amount nor an excluded withdrawal ("regular eligible amount" (a)). Residence is required at
  withdrawal (if acquired before) or from withdrawal to acquisition/death ((g)); late acquisition fails (c) unless
  deemed timely under s. 146.01(2)(c) or death occurs by the end of the completion year. Regs. 104(3) and 104.1(1)
  exempt certified HBP/LLP withdrawals from withholding; if any certified condition fails, the whole payment is withheld
  as a lump sum (an unacquired home still avoids withholding because T1036 certifies intent).

- **Departure and death under HBP/LLP**: Ceasing residence includes the balance less repayments designated within 60
  days after departure (ss. 146.01(5), 146.02(5)). Death includes the balance immediately before death less the year's
  designation (ss. 146.01(6), 146.02(6)), unless a resident surviving spouse elects (7) to assume the balance as a
  deemed eligible amount (and for LLP, the spouse becomes the designated person unless an earlier withdrawal named
  someone else). If both departure and death occur in the same year, both (5) and (6) include the balance in full as
  written (because (6)(a) subtracts only inclusions from prior taxation years).

## Conventions

- Same-day withdrawals and RRIF payments are processed in request order, withdrawals first.
- Next year's deduction limit is stated before next year's `R` and `C`, matching CRA's notice of assessment.
- An empty HBP/LLP repayment designation defaults to nil (entire minimum repayment becomes income).
- On a same-day withdrawal and spouse's death, neither is treated as preceding the other (days have no timestamps). On a
  same-day departure and death, departure precedes death. An undated HBP acquisition is treated as after withdrawal,
  before completion, and before any departure.

## Rounding

- Standard form-line precision: docs/model/conventions.md, A form's precision. T4RSP (boxes 22, 25, 27, 30) and T4RIF
  (boxes 16, 24, 28) are reported in dollars and cents (T4079).
- Schedule 7 line `B`, lump-sum withholding, HBP/LLP instalments `(A - B - C) / (n - D)`, and T1-OVP line 6 (1% of line
  4's total, computed once; monthly taxes shown at the cent do not necessarily sum to line 6) are each rounded to the
  cent, half up, from unrounded working figures (`WorkingMoney`).
- Projected RRSP / money purchase dollar limits round to the nearest $10, half up, never below the prior year's limit
  (s. 147.1(1)).

## Indexing and years

- Standard indexing rules: docs/model/conventions.md, Published and projected years.
- The RRSP dollar limit for year `Y` is the money purchase limit for `Y - 1` (s. 146(1)). Published years use stored
  limits; projected years use the unchained statutory formula (s. 147.1(1)(o)): `$22,000 × AW(Y) / AW(2009)` (starting
  from `reference/registered/rrsp.json`'s stored 2009 and 2027 wage-measure averages, verified at startup to reproduce
  2027's `$36,390`), rounded once to the nearest $10, then floored against the prior year's rounded limit outside the
  chain.
- The dollar limits are stored from 2015's. A year before it is refused (`ValidRrspDates`, "must be 2015 or later: no
  earlier year's figures are stored"), never worked from a later year's limit (docs/model/conventions.md, Published and
  projected years); the limits' file is undated, so the shared `FromFirstStoredYear` has no year of its own to read.
- **Wage-index year convention**: `AW(Y) / AW(Y - 1)` follows the `wages` index's growth in year `Y` (matching CPP's
  YMPE indexing), so year `Y`'s RRSP dollar limit reflects wage growth through `Y - 1`.

## In the projection

- The projection calls the RRSP calculator once per person-year after contributions are booked (and again if a fill adds
  a contribution or less than the full deduction is claimed), using its next-year limit for deposits. It deducts the
  minimum amount that minimizes household tax (all available on a final return), or follows an explicit `rrspDeductions`
  taxable-income floor.
- Earned income is populated from employment pay/benefits, net rental income, net business income (sole proprietorships
  and s. 12(12) flipped properties), and CPP disability pension (s. 146(1)). Group RRSP salary contributions count as
  qualifying group plan amounts (s. 204.2(1.31)) unless `couldStopContributions` is true (default true).
- Spousal attribution periods are queried up front when holding spousal plans to avoid attribution; spousal withdrawals
  and RRIF payments are attributed per contributor pair, and lump-sum withholding uses `LumpSumWithholding.schedule` so
  gross-up draws hit target net amounts to the cent.
- Opening HBP/LLP periods carry forward `A`, `B`, and `C` each year; the projection designates the minimum repayment
  from earliest non-spousal contributions (HBP before LLP), routes shortfalls and departure/death inclusions to line
  12900, and makes the s. 146.01(7)/146.02(7) spousal rollover election at death whenever an eligible surviving spouse
  exists. Home Buyers' Plan withdrawals can be initiated on a dated `HOME` purchase
  (`Property.Purchase.homeBuyersPlanWithdrawals`); no new Lifelong Learning Plan withdrawals are initiated in a plan
  (docs/model/README.md, Scope).
- Each year's contribution room statement (`RoomBook.RrspStatement`) follows T4040 Chart 3: `opening` is A + R − C (line
  44 less line 45) less the contributions carried in not yet deducted, `newRoom` B, and `roomRemaining` opening +
  newRoom − contributed, the next year's unused RRSP deduction room less the contributions carried forward. Neither is
  floored: the unused room "can be positive or negative" (s. 146(1)), s. 257 floors only the deduction limit, so with A
  −$10,000 and B $3,000 the limit is nil and the statement opens at −$10,000 and leaves −$7,000 (scenario
  projections/accounts/rrsp-room-below-nil).
- In non-last years, `YearRoom.settleExcessTax` defers the Part X.1 excess tax to next year's `TaxPaymentSchedule`
  within 90 days after year end (ITA s. 204.3(1), adjusted past holidays under Interpretation Act s. 26), settling on
  December 31 only in the plan's last year.

## Verification

- Verified against CRA's published examples (`src/test/resources/published/rrsp/`, `RrspPublishedExamplesTest`: T4040,
  T4079, the withholding tables and the HBP's and LLP's web pages), pure-JUnit tests worked from the Act before the
  engine ran (`RrspCalculatorTest`: the deduction limit, the deduction, the 1% tax, the attribution, the withholding and
  every refusal; `RepaymentPlansTest`: the HBP and the LLP; `RrspHelpersTest`, `WithholdingScheduleTest`,
  `MoneyPurchaseLimitTest`) and whole cases worked by hand before the engine ran (`RrspWorkedExamplesTest`: a deduction
  limit and an excess whose formulas fall below nil); held to JaCoCo branch coverage of 95% or more and PIT mutation
  testing; and the outside-in form-line and statute manifests (`tools/citations/manifests/`: Schedule 7, the T4RSP, ITA
  s. 146, 146.01, 146.02, 147.5, 204.1 to 204.3). Validator refusals are tested in `RrspCalculatorTest`, while the
  endpoint keeps its JSON-reader `invalid-*` scenario for the 400 error-response shape. Its exclusions are in
  `src/main/resources/scope/personal-registered-rrsp.json`.
- Published-example caveats: HBP Suzanne's chart is codified from its table values (its prose shifts the $8,000
  repayment by a year, contradicting its own balances); LLP Paul's 2026 minimum is published as `$2,177` (truncated) vs.
  the statutory `$2,177.78` (`sourceDeparts`); LLP Patrick's partial-repayment wording is superseded by "excluded
  withdrawal" (b)(ii)'s full-repayment rule; LLP Stephen (90-day plan value) and HBP participation dates are outside
  request scope (Scope).
