# Canada Pension Plan

## Scope

- Not covered: docs/model/README.md, Scope (the CPP before 1975, broken cohabitation within a survivor's marriage test,
  pre-1987 death benefits and starts, pension assignment cancellation/agreements, revoking a stop-contribution election
  mid-year, pre-1998 disability rules, and credit splitting at separation in the projection).
- Requests reaching before 1974 (`CppRules.modelledFrom`: a benefit first paid, survivor's own pension indexed from,
  disability deemed, or death before 1974, or an `EACH_AGE` birth before December 1913) are refused on their field.

## Sources

- Canada Pension Plan and Canada Pension Plan Regulations; Canada-United States social security agreement;
  Interpretation Act ss. 28, 30, 37(1) (stored in `src/test/resources/law/`). Pensions are the Act's figures
  (`@Statute`).
- ESDC Statement of Contributions page, CRA T4A(P) page, Form CPT30, and T4001 (stored in `src/test/resources/forms/`);
  ISP1300 (the survivor's application, whose dates `Survivor` names its fields after) is not stored.
- Reference data: `reference/cpp/<year>.json` (YMPE, YAMPE, `ympeBeforeRounding`, rates) and
  `reference/cpp/retirement-pension.json` (`pensionIndexRatios`).

## How it works

### Retirement pension and drop-outs

- Calculates from a Service Canada estimate at 65 (adjusted by start age) or from a Statement of Contributions earnings
  record, including base, first additional, and second additional enhancements, start-age adjustments, and disability
  exclusions.
- **Contributory period and earnings**: Ends the month before pension start, at latest the 70th birthday's month (s.
  49(b), s. 2(2)). Earnings at or under the year's basic exemption ($3,500 from 1998; before, 12% of the YMPE to 1974
  and 10% from 1975, rounded down to $100, s. 20) count as nil (s. 53(1)). In the start year, the exemption and YMPE are
  prorated by months before start (ss. 19(d), 53(2)); second additional contributions use the full-year band (ss.
  8(1.2), 17.1, 53.2(1)(b)). Additional pensions average the 480 highest months (ss. 48.1, 48.2).
- **Base drop-outs (s. 48, in order)**:
  1. *Child-rearing*: Years at or under the basic exemption while a family allowance recipient drop out of the
     contributory period (s. 49(d)); other recipient months below the s. 48(1) average are deducted together if doing so
     raises the pension (lowest first if capped by the basic number of months, 120 less disability months, s. 42(1), s.
     48(2)). `familyAllowanceMonths` keeps months before the child turns 7 (s. 2(2)).
  2. *Post-65 drop-out*: As many lowest months as there are months after 65 (s. 48(3)), floor at the basic number.
  3. *General drop-out*: 15% before 2012, 16% in 2012-2013, 17% from 2014 (s. 48(4)(a)(i)), rounded up to a whole month,
     floor at 120 months.
- **Child-rearing attribution for enhancements (ss. 53.3-53.6)**: A year in the additional contributory periods while a
  family allowance recipient is attributed the greater (by more than half a cent) of its own earnings and the 5-year
  pre-child average ratio times the year's YMPE (first additional, with 0.4 per month short of 36) or YAMPE-YMPE band
  (second additional), taking the greatest across children.
- **Start-age adjustments (s. 46(3), (3.1); Regs. ss. 78.3-78.4)**: From 2011, early reduction rises from 0.50%/month to
  0.60%/month (from 2016); deferral increase rises from 0.57%/month to 0.70%/month (from 2013). For 1987-2010,
  0.50%/month either way. Maximum adjustment is 60 months. MPEA averages the year's YMPE and the prior 4 years (2 before
  1998 or for births before 1933; 3 in 1998, s. 42(1)).

### Survivor's pension and death benefit

- **Survivor's pension (s. 58)**: Combined with the survivor's own retirement pension, each part (base, first/second
  additional) loses the lesser of 40% of itself and 40% of the survivor's own same part (before start-age adjustment),
  and the base part is capped so the survivor's own base plus survivor base does not exceed 25% of 1/12 of one year's
  MPEA (the later of the year the survivor first became qualified and the year their own pension started, unrounded in
  that year and adjusted from it a year at a time under s. 45(2), the ratio to three decimals and the amount to the
  cent, Regs. s. 62; floored at nil). The survivor's own parts are adjusted the same way from the year they're given in;
  in a year before that one (a pension already paid, given in a later year's dollars), s. 45(2) running only forward,
  they are taken back by the Pension Index, unrounded. They first became qualified the month after the first month they
  met s. 44(1)(d)'s criteria (s. 58(9)): the death's after 2018, so a December death's ceiling is the next year's;
  before 2019, the death's where they were 35 or 65, had dependent children or were disabled then, else the first month
  they were disabled, reached 65 (s. 2(2)), or January 2019. Own pensions begun before 1998 or survivors 65+ born before
  1933 use s. 58(2)(b)/(d) (no 40% offset, 3-year YMPE average ceiling). The 60% rate starts the month after the 65th
  birthday (s. 2(2)). Under 65 beside an own pension begun after 1997 (s. 58(2)(a)), in a month a post-retirement
  disability benefit of the survivor's own is payable (`postRetirementDisabilityBenefits`), the greater of it (s. 59.2's
  amount for the year) and the flat rate stands in for the flat rate ((a)(i)(A)): its excess over the year's flat rate
  is added to the amount in pay. Its start or end is no event of s. 58(3): the portions keep the month they were raised
  to and their yearly adjustment.
- **Recomputation and indexing**: Computed at first payable month and recomputed on each s. 58(3) event (turning 65,
  retirement/survivor pension commencing, disability, and (e) an adjustment of the survivor's own pension under s.
  55.2(9), from the month the reworked pension is first paid, the month after the division) from the deceased's
  unadjusted parts grown by the span's Pension Index ratio, then rated (37.5% or 60%) and summed; between events,
  adjusted each January as one benefit under s. 45(2). The flat rate (s. 58(1.1)) chains from 1986's `$91.06` by annual
  Pension Index ratios (`$238.17` in 2026). On death before pension start, the deceased's contributory period ends with
  the death month (s. 49(b)), averaged over at least 36 months (s. 57(3)).
- **Marriage-within-one-year rule (s. 63(7), (7.1))**: No survivor's pension is payable if death occurs within 12 months
  of marriage without expected survival (`survivalExpected`), unless continuous cohabitation during and immediately
  before marriage totals at least one year (counted inclusively from `cohabitedFrom`).
- **Pre-2019 under-65 rules**: For months before 2019, a survivor under 65 must be 35+ at death, have dependent children
  (`dependentChildrenUntil`), or be disabled (`disabilities`), with a 1/120-per-month reduction under age 45 on the
  37.5% portion (s. 58(1)(a)). One qualified by a disability alone is paid from the month after the first month from the
  death they are disabled (s. 72(a)(ii)), and only for the months they are disabled: s. 44(1)(d)(i)(B) fixes (I) and
  (II) at the death ("had at the time of the death of the contributor reached 35 years of age", "was at the time of the
  death of the contributor a survivor with dependent children") but has (III) in the present, "is disabled", a condition
  of each month's payment; s. 73(1)'s "shall continue to be paid during the lifetime" is "Subject to this Act", so
  subject to it. A later spell of disability is paid again from its first month, reduced: s. 58(1)(a)(iv) reduces the
  37.5% portion "if at any time after the death of the contributor the survivor ceases to be ... disabled and is not at
  that time a survivor with dependent children" by 1/120 for each month the survivor's age then is under 45, read as it
  stands, for every survivor (one paid under (III) included) and for each time they cease, the reductions added; one who
  ceased under 35 has the portion reduced to nil, so the later spell pays the flat rate alone.
- **Death benefit (s. 57, not indexed)**: `$2,500` for deaths after 2018 (s. 57(1)(b)), or `$5,000` after 2024 if the
  contributor received neither retirement nor disability pension and no survivor's pension is payable under s. 44(1)(d)
  (s. 57(1.2)). A disability pension is received where one is payable for a month to the death's, on the record as it
  stood for that month: one a division would make payable only for the month it takes place in or before is never paid
  (s. 55.2(9)), so it isn't received. Pre-2019 (from 1987): lesser of 6 months' s. 57(2)(c) pension (unrounded) and 10%
  of death-year YMPE (capped at `$2,500` after 1997). Both survivor and death benefits require the s. 44(3) minimum
  qualifying period (base contributions in at least 1/3 of contributory years, minimum 3, or 10 years; post-65
  non-contributory years excluded).

### Pension sharing (assignment)

- Under s. 65.1 and Regs. s. 78.2 (`assignment`), approved when both pensions are payable (s. 65.1(6)) or the
  contributor's is and the non-contributing spouse is 60+ (s. 65.1(7)), commencing the next month (s. 65.1(10)) and
  ending on death, 12th month after separation, non-contributor contributing, or divorce (s. 65.1(11)).
- Each part (before start-age adjustment, indexed by s. 45) assigns `50% × cohabitation months / joint contributory
  period months`, capped at the month's pension. Post-retirement benefits are not shared.

### Contributions and credit splitting

- **Monthly contributions (ss. 12, 17, 19)**: Pay is pensionable from the month after the 18th birthday through the
  month of the 70th birthday, death, or stop election (prorated in partial years; see docs/model/payroll.md for T4127
  pay-period proration).
- **Credit splitting (ss. 55, 55.1; Regs. ss. 78, 78.1)**: `divisions` splits both spouses' unadjusted pensionable
  earnings equally across cohabitation years (excluding months under 18, from 70, in receipt of retirement pension,
  disability months for base, and years where combined base/first-additional earnings do not exceed twice the basic
  exemption; each spouse's basic exemption, YMPE, and YAMPE are prorated by their non-excluded months before retirement
  pension start, ss. 53(2), 53.1(2), 53.2(2)). For a former disability pension recipient whose retirement pension is
  reduced by a division (s. 46(2)), the base portion is the weighted average of the undivided base (with the same
  disability exclusions, weighted by months excluded by reason of disability, s. 49(c)) and the divided base (weighted
  by months in the s. 49 contributory period), rounded to the cent half up, before start-age adjustments. Under s. 44.2
  (`dividedWhileSeparated`), a post-2024 division while separated bars a survivor's pension unless they later cohabited
  continuously for a year; under s. 73(3) (`dividedWhileSeparatedIn`), a division under s. 55.1(1)(b) approved on or
  after January 1, 2025 ceases a survivor's pension with the payment for its effective approval month (or bars it
  altogether if at or before death).

### Post-retirement benefit and stopping contributions

- **Post-retirement benefit (s. 59.1)**: Pensionable earnings while receiving a retirement pension earn a monthly PRB
  from the next January, indexed for life, adjusted by age on January 1 (s. 2(2) age; 70+ uses 70's factor). Not shared
  and excluded from survivor pension offsets.
- **Stopping contributions (CPT30, `electedToStop`)**: An employee aged 65 to under 70 receiving a CPP retirement
  pension may elect to stop via CPT30, effective the first of the next month (s. 12(1.1)(b)). That year's basic
  exemption, YMPE, and YAMPE are prorated by months *before* the election month (ss. 17(b), 17.1(b), 19(b)).

### Disability and children's benefits

- **Disability pension (ss. 44(1)(b), 44(2), 56, 69, 70)**: Payable under age 65 (not receiving retirement pension) on
  the 4-of-last-6-years (or 25-year / 3-of-last-6 from March 2008, S.C. 2007, c. 11) MQP, from the 4th month after
  deemed disabled (or next month where one was received in the five years before), ending at recovery, retirement
  pension, 65th birthday month (s. 70(1)(c), which deems retirement pension start the next month under s. 70(2)), or
  death. Amount: flat rate (`$610.46` in 2026) + 75% of retirement pension parts (floor 48 months, or 24 in 1997).
  Disability months drop out of the base contributory period (s. 49(c)): the months after the one deemed to the last
  payable, of a disability whose pension is payable for at least one month as s. 55.2(9) leaves it (each disability
  decided on the record as it stood in its month, one a later division qualifies paid from the month after that
  division). The Act never lists the months "excluded ... by reason of disability"; it ties them to a benefit that
  became payable (s. 51(1)'s B, "a benefit first became payable ... that caused a month ... to be excluded"; s.
  13(1)(a), 52(1)(a), (b): the period "ends ... by reason of disability" and resumes after "a disability pension ceases
  to be payable"). So a disability a division would qualify only for months at or before the division takes place
  excludes nothing, and one paid from the month after a division excludes its whole run, the unpaid months with it as
  the waiting months are (s. 55.2(9) limits payment, not the month deemed; the alternative not taken, only the months
  paid, would treat those like no other unpaid month). The same months are read wherever the excluded months are: the
  proration of the YMPE and the exemption, the drop-ins, s. 51(1)'s B, the survivor's basis, s. 70(2), s. 57(1.2)(c) and
  a later disability's own decision: its contributory period's months "excluded ... by reason of disability" (s.
  44(2)(b)(iii)), a pension "in receipt" in the five years before (s. 69, 70.01) and a previous benefit's cessation (s.
  44(2)(a)(ii)) are those of the earlier disabilities as paid, so one a division never pays takes nothing out of it. s.
  51(1)'s B, read whole: (a)'s C is the MPEA "for the year in which a benefit first became payable ... that caused a
  month ... to be excluded", the disability benefit that caused the exclusion; E and (b)'s G are "for the year in which
  a benefit becomes payable", the benefit being calculated. Each takes the year of its benefit's first month payable as
  s. 55.2(9) leaves it: a disability pension a division makes payable becomes payable in the month after the division,
  so a retirement pension's C and the disability pension's own G are that month's year, not the year it would have been
  payable on the divided record throughout. Disability months prorate YMPE/exemption (ss. 17(a), 19(a)), and receive 70%
  drop-in values for enhancements (ss. 51.1-51.3).
- **Post-retirement disability benefit (ss. 44(1)(h), 59.2, 70.01-70.02)**: Flat amount (`$610.46` in 2026) for
  retirement pensioners under 65 deemed disabled after 2018, ending the month after the 65th birthday (s. 2(2)).
- **Combined survivor and disability pension (ss. 58(6)-(7), Regs. s. 54.4)**: Caps the combined flat rate and
  earnings-related portions from the later commencement year, then indexes annually. Under s. 58(7)
  (`fullDisabilityPensionRequest`), pays full disability pension and adjusts the survivor's pension instead (keeping
  full RRSP earned income under ITA s. 146(1)(b.1)).
- **Children's benefits (ss. 44(1)(e)-(f), 59, 74-76)**: Flat monthly amount (`$307.81` in 2026; half for part-time
  students, `$153.91`) for dependent children under 18 (or to 25 while in school) of disabled or deceased contributors,
  paid to the presumed-responsible parent under 18 and to the child from 18 (`paidToChildFrom`).

### Income received by month

- An earnings record may supply monthly `incomeReceived` (s. 12(1)) for years not in `earnings`. The calculator filters
  months to the contributory window (after 18 through 70, stop election, death, excluding disability pension months),
  reads MQP earnings through the deemed-disabled month for disability claims (s. 44(2)), and derives post-retirement
  earnings from the pension start year onward. `EACH_AGE` accepts `electedToStop` for starts already in pay by that
  month.

## Readings

- **Family allowance recipient age 7 (Regs. s. 77(1)(c))**: Reached at the beginning of the month after the 7th birthday
  (CPP Act s. 2(2)), not on the birthday itself (e.g. a child born March 1, 2020 counts through March 2027).

- **Child-rearing drop-out, disability, and division paradoxes**: Because s. 48(2) deducts months below the whole-period
  average as an all-or-nothing block, additional earnings can lower the average and keep a previously dropped month in,
  lowering the pension. Similarly, a contribution or child-rearing year that brings a post-60 disability pension into
  pay triggers s. 51(1) B(a) (re-indexing all earnings by prices from the disability year's MPEA instead of wage-grown
  start-year MPEA), which can lower the retirement pension; and in a divided year, additional earnings that push
  combined earnings past s. 55.2(8)(a)'s twice-basic-exemption threshold trigger a 50/50 split that can lower the
  contributor's pension. Kept as written.

- **s. 46(2) former disability pensioner protection**: Applies as written whenever a division reduces the retirement
  pension otherwise payable (total basic monthly amount lower with the division than without, using the same disability
  exclusions). Because s. 55.2(8.1) and (8.2) divide additional earnings without excluding disability months, a division
  can theoretically lower the total pension while raising the paragraph (1)(a) base portion, in which case the formula's
  weighted average pulls the base toward the lower undivided base. Kept as written.

- **Enhancement attribution `F(a)` (s. 53.3)**: Read as the ratio of the prior child's attributed amount to that year's
  YMPE/band so all terms in the formula are commensurate shares; "greater" requires exceeding own earnings by more than
  half a cent.

- **CPT30 making-month proration vs. CRA administrative practice**: ss. 17(b), 17.1(b), and 19(b) prorate by months
  *before* the election is made (6 months for a July election; CRA's T4001 counts 7). As written, the making month's pay
  remains contributory (s. 12(1)(c)) with no extra monthly room, and a January election leaves the year's maximums nil.
  CPT30's own earliest/latest dates (day after 65th birthday through day before 70th, Interpretation Act s. 30) govern
  when the election may be made (`ContributionTables.stopElectionMadeIn`).

- **Start-year PRB second additional oddity (s. 59.1(6))**: Subtracts prorated YAMPE (not the YAMPE-YMPE band) from the
  second additional band, leaving no second additional PRB in the start year if the pension starts in March or later.
  Kept as written.

- **Pension sharing pre-2019 cohabitation oddity (s. 65.1(9), Regs. s. 78.2)**: The cohabitation period is clipped to
  the base joint contributory period, not the 2019/2024 additional periods, so pre-2019 cohabitation months inflate the
  additional-part fraction (capped at the month's pension under s. 65.1(1)). Kept as written.

- **Pre-2019 survivor double reduction (s. 58(1)(a))**: The second reduction on ceasing to be disabled or have dependent
  children has no "unless" clause, so each cessation adds a reduction. Kept as written.

- **s. 57(1.2) `$5,000` death benefit**: "Payable under paragraph 44(1)(d)" tests entitlement, not payment amount; a
  survivor whose combined pension nets to `$0` still has a pension payable, leaving the death benefit at `$2,500`.

- **Pension Index ratio rounding (Regs. s. 62(3))**: Rounded to three decimals on the fourth digit alone (after
  12-decimal intermediate precision for constant plan inflation).

- **The survivor's own pension beside a reduced survivor's pension (s. 46(5))**: each month both are payable, the
  response gives the reduction (`reduction`) and the own pension (`retirementPension`). The reduction is of the
  survivor's pension as a whole: s. 58(1)'s amount for the month (worked out in the months the amount paid is, and
  adjusted the same way between them) less the amount paid (a post-retirement disability benefit's excess included), not
  below nil. Where the own pension's factor is below 1, it applies to the basic amount less the reduction brought to the
  dollars the own amounts are in (at most the basic amount), the reduction added back: (B − R') × F + R', to the cent,
  then adjusted from that year (s. 45(2)). Readings:

  - "Receives" a survivor's pension includes a month s. 58(2) brings it to nil, the condition being the reduction itself
    (as s. 57(1.2)'s "payable" is read); the plain sense, that nothing is received in a nil month and s. 46(5) gives
    nothing there, is the alternative not taken.
  - The ratio isn't s. 45(2)'s, so unrounded. The Act's is the Pension Index of the year the pension first commenced to
    be payable over the month's year's, on a basic amount in that year's dollars; the request gives the amounts in
    `indexedFrom`'s dollars (the first payment's year, or a Service Canada estimate's for a pension already paid), so
    that year stands in for the start's. The two agree up to s. 45(2)'s rounded ratios between them.
  - The own pension is read as it stands in each month (s. 46(5)'s "at that time"): its parts and its factor
    (`adjustmentFactor`, else s. 46(3) or (3.1)'s for the first payment) until a division of the survivor's own after
    its start reworks it (s. 46(4)), then the parts and the factor the request gives from the month after (`reworked`,
    each from its `from` until the next), both for s. 58(2)'s reduction and for the own pension paid. A rework's parts
    are in `indexedFrom`'s dollars as the start's are, adjusted from that year. The own estimate's response gives its
    reworks in that shape (`reworked`), and the projection passes them to the survivor's pension.
- **A division's day (s. 46(4), (6), 55.2(9); Regulations s. 54.2)**: a division takes place in the month `tookPlace`
  gives (T), its credits in the record from the month after. The retirement pension first payable in S is worked on the
  record as it stands then: the divisions that took place before S. One that took place after the person reached 65
  (M65) and before S is in it, but its increase E (the basic amount with it less without it, each at S) takes the factor
  of the months from T to S alone, 1 + (S − T) × the rate for S, at most 60 months (s. 46(6)); the start's factor takes
  the rest, and the pension's `adjustmentFactor` is the sum over its basic amount (several such divisions one at a time,
  in the order they took place, those of one month in the request's order: each division under s. 55 or 55.1 is its own,
  so "any increase ... attributable to the division" is each one's with those before it less without it; an E of nil or
  less takes the start's factor). One that took place at or after S reworks the pension from T + 1 (s. 46(4)): (F1 ×
  P1 + F2 × E), F1 the start's factor ("the adjustment factor ... at the time the retirement pension first became
  payable": where s. 46(6) set it, the single factor of the whole pension at its start, not the bare age factor), F2 the
  lesser of 1 and the factor of a pension first payable in T + 1, P1 and P2 the basic amounts immediately before and
  following it; one that brings no increase isn't s. 46(4)'s, so the factor applicable before it stays on P2 ("the
  adjustment factor applicable after the increase", where an earlier one brought one; else F1). Divisions after the
  start are taken one at a time in the same order, those of one month one rework from T + 1, as the last of them leaves
  it. The reworked amount is in the start's dollars, adjusted each January from the start's year (s. 45(2)), and shows
  in `inPay` from T + 1; `pension` stays the pension at its first payment.

- **Two divisions after the start (s. 46(4), an oddity)**: each is reworked in the order they took place with F1 the
  start's factor, as the words have it (F1 "the adjustment factor ... at the time the retirement pension first became
  payable", each time), so the second's rework puts the start's factor on the first's increase and the first's F2 is
  lost. A division between them that brings no increase keeps the first's factor only until the next increase, whose
  rework puts F1 on P1 all the same.

- **Every other figure by month (s. 55.2(9))**: what a death leaves (the survivor's basis, the minimum qualifying
  period, the death benefit, the survivor's pension) is worked on the record as it stood at the death (the divisions
  that took place before its month); a division after the death (s. 55.1(1)(b)(ii)) changes the survivor's pension from
  the month after it, worked as though in the record throughout. Each disability is decided on the record as it stood in
  the month it's deemed, but a benefit first payable after the month following a division is decided, its qualification
  with it, on the record then, the division in it (s. 55.2(9) reaching only a benefit payable by that month), and a
  disability pension's amounts from the month after a later division are worked as though that division were in the
  record throughout (`inPay`'s entry for that month). The assignment's portions (s. 65.1(9)) are of each spouse's
  pension as reworked from the month after a division on their own record after its start (`assignment.inPay`). Where
  every start age is asked, each start's break-even streams follow its pension reworked by a division after that start,
  real and nominal.

- **Payable from a later division (s. 55.2(9))**: a benefit that "becomes payable" subject to a division is paid from
  the month after it, never for its month or before. A survivor's pension the death left short of the minimum qualifying
  period is paid from the month after a division after the death that brings the period to it (the response's
  `qualification` stays the death's); the death benefit, for the death, is the death's alone. A disability that gave
  nothing on the record as it stood when deemed gives what the record after a later division gives, from the month after
  it; so a retirement pension is deemed applied for at 65 (s. 70(2)) only where a disability pension is so paid for the
  65th birthday's month: one a division taking place in or after that month would make payable deems none, and the
  pension commences when asked. The children's benefits are each month's on the record as it stands then: a disabled
  contributor's child's benefit with the disability pension, an orphan's with the minimum qualifying period as that
  record has it, a run that goes on across a division joined into one.

## Conventions

- **Component rounding**: Base, first additional, and second additional portions (and PRB portions) are each rounded to
  the cent, half up, before summing (matches all ESDC published maximums).
- **Future earnings**: `futureEarnings` fills years after the last year in `earnings`/`incomeReceived` (or from as-of
  year) through the last day of work (final year prorated), written at the cent, half up.
- **Pay-period year**: Under CPP Regs. s. 5(6), a pay period is treated as ending in the calendar year of its `payDate`
  (requests have pay dates, not period end dates).
- **Latest start age**: The projection caps CPP start at age 70 (the law sets no upper limit, though increases stop
  after 60 months).
- **A division with no month** (`divisions[].tookPlace` left out): taken as before the person reached 65 and before the
  first payment, its credits in the record from the start, so every request without it and ESDC's published credit-split
  example keep their figures (the owner, 2026-12-11). Left out only where it can be so: where its `to` year is before
  the year the person reaches 65 and the first payment's (EACH_AGE: the year they reach 60); elsewhere it's refused. Not
  chosen: the month required always. A `tookPlace` before the `to` year is refused (a division takes place in that year
  at the earliest: a divorce with no year apart, s. 55.1(1)(c)(i)).

## Rounding

- Standard form/slip precision: docs/model/conventions.md, A form's precision. T4A(P) and Statement of Contributions
  amounts are at the cent.
- Working figures (`WorkingMoney`) stay unrounded through MPEA, prorated maximums/exemptions, earnings ratios,
  divisions, survivor ceilings, combined benefits, pre-2019 death benefits, and Service Canada estimates, rounding once
  at the cent, half up, for each part/benefit/transfer. Pension sharing rounds the net transfer between spouses once so
  payments sum to the two pensions. Real break-even compares unrounded real amounts.

## Indexing and years

- Standard indexing rules: docs/model/conventions.md, Published and projected years.
- Published `pensionIndexRatios` run through 2026 (`reference/cpp/retirement-pension.json`); later years follow
  `prices`, rounded to 3 decimals (Regs. s. 62), applied to the prior year's **rounded** benefit.
- A benefit in pay (each `inPay` of a ONE_START's response) is given by month: an entry for its first month (or the
  January of the year its amounts are in, where later), then each January, each the amount payable for that month and
  every month after until the next; a reader takes the last entry at or before the month. An entry in another month
  marks a change in the year (s. 55.2(9): from the month after a division).
- YMPE indexes from prior year's unrounded value (`ympeBeforeRounding`, s. 18(1)(c)) by `wages`, floored at prior YMPE
  outside the chain and rounded down to `$100`. YAMPE is not chained: `1.14 × rounded YMPE`, rounded down to `$100` (s.
  18.1(1)(b), (2)).

## In the projection

- The projection feeds monthly employment pay and taxable benefits (`incomeReceived`) alongside opening Statement of
  Contributions years or a Service Canada estimate. `CppElection` dates `stopsContributing` in the first month the
  person is both past 65 and receiving CPP (none if 70 or death arrives first).
- Disability pensions (`CPP_DISABILITY`, RRSP earned income) and post-retirement disability benefits
  (`CPP_POST_RETIREMENT_DISABILITY`) are booked monthly; disability months are excluded from the earnings record and
  prorate household return CPP maximums.
- `cppSharing` requests assignment from the first eligible month (using `cohabitationStartDate`, union start, or full
  joint period for pre-plan unions) and books assigned amounts.
- Death benefits are paid to the estate the month after death (`docs/model/estates.md`). Children's benefits
  (`CPP_CHILD`) are booked untaxed to the presumed-responsible parent while alive (including from age 18, as children
  have no accounts in the plan; dependant returns in `DependantReturns` cover school-year tuition transfers and RESP
  EAPs, not child CPP benefits).

## Verification

- Verified per docs/model/README.md, How each calculator is verified, against ESDC's published maximums, survivor
  maximums, and John & Maria credit-splitting example (`src/test/resources/published/cpp-estimate/`) and an isolated
  reference model (`cpp.specification`). The base contribution rate is Schedule 1's for the year: 4.95% to 2026 and
  4.75% from 2027 (9.9% and 9.5% self-employed; S.C. 2026, c. 22, ss. 41 to 43), `cpp/2027.json`'s, and a projected
  year's is the last stored year's.
- The model's comparison is the estimate's worked examples' test (docs/testing.md, Scenarios): every case once worked by
  hand (divisions before and after the start and after 65, disability made payable by a division, the death benefit, the
  survivor's pension with its ceiling and s. 46(5)) is a rule in its scope, so none is kept apart. Validator refusals
  are held through the calculator itself (`CppValidationTest`), and the endpoint keeps its JSON-reader `invalid-*`
  scenarios (`invalid-prices`, `invalid-prices-year`, covering the 400 response shape) and wire-contract snapshots:
  `wire-contract` (each start age), `-disability` (a disability pension, a child's benefit), `-reworked` (a pension
  reworked by a division, a disability with no pension), `-assignment` (pension sharing), `-death` (a death on the
  record, the survivor's basis and pension) and `-survivor-estimate` (a death on Service Canada's estimate).
