# Payroll

## Scope

- A pay or employer year before the first stored table (2025) is refused, on `year` (docs/model/conventions.md,
  Published and projected years).
- Not covered: `src/main/resources/scope/payroll.json`, the calculator's own exclusions (TSO-authorized credits and
  labour-sponsored shares, TD1X commissions, payroll FHSA, CPT20 elections, non-salary remuneration, foreign and exempt
  employment, reduced EI for a wage-loss plan, the EHT's charities, partnerships and amalgamations, T4130 hardship
  spreading and T4001 extra-tax requests, opening short-pay balances, the slips' identification and boxes not met,
  T4127's federal formulas and Option 2, the TD1's lines behind its total, Quebec's and other provinces' lines, and the
  request fields the projection leaves to standalone callers); and docs/model/README.md, Scope (provinces other than
  Ontario, a year before the first stored table, s. 70(3) transfers of salary owed at death).

## Sources

- Income Tax Regulations Part I (ss. 100-110 and Schedule I); Canada Pension Plan and Regulations; Employment Insurance
  Act and Insurable Earnings and Collection of Premiums Regulations; Ontario Taxation Act, 2007 s. 137 and O. Reg.
  138/17 s. 2; Ontario Employer Health Tax Act and R.R.O. 1990, Reg. 319; Interpretation Act ss. 26, 28, 35(1);
  Legislation Act, 2006 ss. 88, 89 (stored in `src/test/resources/law/`).
- CRA T4127 (Jan 2025, Jan 2026, Jul 2026), T4001 (Rev. 25, including PD7A), RC4120, T4130, T4011, T4 slip, Form CPT30;
  Ontario EHT Return Guide (2272E) and Associated Employers Exemption Allocation (2262E) (stored in
  `src/test/resources/forms/`).
- Reference data: `reference/cpp/<year>.json`, `reference/ei/<year>.json`, `reference/tax/personal/<year>/`,
  `reference/payroll/remuneration-ranges/federal.json`, `reference/payroll/non-periodic/`,
  `reference/payroll/remittances.json`, and `reference/payroll/payroll-tax/on.json`.

## How it works

### Federal and Ontario withholding

- **Federal (Income Tax Regulations ss. 102, 103, 106, Schedule I)**: No federal provision adopts T4127, so periodic
  payments follow Reg. 102(1): notional annual remuneration = Schedule I range mid-point (of pay net of s. 100(3)/(3.1)
  deductions: RPP, union dues, RRSP, support, actual enhanced CPP deducted under Regs. ss. 5/5.1, northern deduction) ×
  pay periods `B`, taxed under ITA s. 117(2) less Schedule I s. 2 personal-credit mid-point, base CPP, and EI, divided
  by `B` to the nearest 5 cents. Schedule I's pay period is the pay's frequency, the reference file naming each by
  `Frequency` ((f) 10 monthly `MONTHLY_FOR_TEN_MONTHS`, (h) 22 pay periods per annum `TWENTY_TWO_A_YEAR`). Above
  Schedule I's ranges (or for a period it has none for: hourly, ten months' semi-monthly, quarterly, semi-annual or
  annual pays), Reg. 106(1) applies the proportion of expected annual tax (including the Canada employment amount and
  actual TD1 claim) on expected annual remuneration. "The aggregate of all remuneration that may reasonably be expected
  to be paid ... in respect of that taxation year" is the year as the employer knows it at the payment (the owner,
  2026-12-16): what the year has already paid as s. 100(3) left it (the year to date given, then the pays listed
  before), this pay period's payments, and each pay period listed after it as one payment of this pay period's regular
  pay as s. 100(3) would leave it (the year s. 103(1)'s `$5,000` test expects). A pay listed after at another frequency
  than this pay's is no pay period of this pay's schedule, so isn't one of them (the plan's yearly salary followed by a
  monthly pay into an RRSP: `projections/corporations/salary-rrsp-pay-after-last`), as a payment not on a pay day isn't.
  A bonus a listed pay paid is in it as s. 100(3) left it: less the registered plan contributions deducted from it and
  the enhanced CPP the CPP Regulations deducted from it (s. 100(3)(e): s. 5(3)'s rates on the whole bonus, s. 5.1's
  second additional), not T4127's pro-rata share of the pay's (F5B); quarterly 2026, $11,000 with a $3,000 bonus in
  March, the bonus counts $3,000 − $30.00 = $2,970.00 in June's year, not $2,971.87. The year to date's bonuses, given
  as a total, are less its F4 and F5BYTD. A pay period with no pay listed and no year to date showing it isn't paid: a
  single pay with no year to date is its year's only pay. So the request lists the year's pays, or gives the year to
  date, for the year it expects. Quarterly, $10,000, $10,000, then $30,000 with one pay listed after: the third pay
  expects $10,000 + $10,000 + $30,000 + $30,000 = $80,000, not its own $30,000 four times ($120,000). The pay period is
  the unit (s. 102(1)(c): "the total of ... the payment ... made in the pay period"; s. 106(1)(b): "for a pay period";
  an independent reading, 2026-12-14): a later payment of a pay period (of the same pay day as an earlier one) expects
  the earlier payments as s. 100(3) left them and itself; a later payment of the same pay period isn't another pay, and
  the payments listed for one later pay period (a payment made before its pay day among them) are one later pay; a later
  payment not made on a pay day (`notOnPayDay`) pays no pay period, so is none (its rate where it's the pay worked:
  Conventions, The rate of the later pay periods). A later pay is taken as s. 100(3) would leave it after the directed
  deductions its payments make and its own CPP, worked with the period's whole share of the basic exemption (CPP Regs.
  s. 5(2)) from the year to date the period began with, each worked alone as a pay of its own on a year of pays like it
  (all in months CPP covers where it is, its own tax not worked on the year's mix of later pays; a convention: no Act
  sizes what a pay only expected deducts). Semi-annual, $20,000 then $35,000 the same day in June, with December's
  $55,000 listed: the second payment expects $19,817.50 + $34,650.00 + $54,467.50 = $108,935.00, not itself twice
  ($69,317.50), and withholds $4,887.07 of the $15,364.31 expected. Arrears, a bonus and a lapse's benefit are each
  counted once, in the payment that pays them. The tax expected takes its base CPP credit on the year's pensionable
  earnings counted the same way (ITA s. 118.7: the contributions payable, on pensionable earnings alone): what's been
  paid as it was paid, its pensionable earnings (the year to date's, then each pay's); this pay at its pensionable
  earnings, nil in a month CPP doesn't cover (CPP Act s. 12(1): before the 18th birthday's month, after the 70th's, a
  disability's months, after an election to stop); and each later pay period at the rate where its pay is in a month CPP
  covers, none where it isn't; at most the maximum for the year's contributory months. A later pay period in a month CPP
  doesn't cover deducts no enhanced CPP either (s. 100(3)(e)); one in a month it covers after this pay in one it doesn't
  deducts what the period's regular pay alone would. With no CPP taking its cash, a later pay CPP doesn't cover deducts
  the directed deductions (support, union dues, RPP contributions: s. 100(3)) its cash then bears, worked as the
  period's regular pay alone on a year of pays like it: where benefits leave this pay's cash short of them, they come
  off those later pays all the same. After a bonus paid alone in a month CPP doesn't cover, whose period's regular pay
  had arrears, the later pays in months it covers deduct the enhanced CPP that regular pay without its arrears would as
  a pay of its own (without arrears, the enhanced CPP given for it). Quarterly 2026, $12,000 a quarter to someone
  turning 70 in March, with June's, September's and December's pays listed: each pay expects $12,000 − $111.25 (March's
  enhanced CPP) + 3 × $12,000 = $47,888.75 and credits the base CPP on March's $12,000 alone, withholding $994.12 in
  March and $1,003.42 after, not $977.89 and $991.87. Its EI credit is on the insurable earnings the same way: what's
  been paid as it was insurable, a bonus's cash with the pay that paid it and none from a pay EI didn't apply to. The
  alternatives not taken: every other pay period at this pay's rate, whatever the year has paid or will (it expects a
  raise or a part year wrong, the quarterly example's $120,000); a field for the pays left in the year (the list and the
  year to date already say it); each payment its own pay period's only one (leaves the period's earlier payment out of
  the year).
- **Ontario (O. Reg. 138/17 s. 2)**: Uses T4127 Option 1 (`A = [P × (I - F - F2 - F5A - U1)] - HD - F1`, plus bonus
  terms), including Ontario surtax, health premium, and tax reduction, withholding `T2 / P` to the cent. Supports
  pre-May 1997 support orders (`F2`, line 22000), union dues (`U1`, line 21200), northern residents (`HD`, line 25500,
  capped at 20% of net income under s. 110.7(1)(b)(i)), and TSO-authorized deductions (`F1`, `authorizedDeductions`,
  including s. 8(1)(f) `commissionEmployeeExpenses` excluded from the AMT 50% add-back on T691 line 70). T4127's
  non-negative floor on each term of `A` holds at least the payment's base CPP and EI deducted.

### Bonuses, retroactive increases, arrears, and taxable benefits

- **Bonuses and retroactive increases (Reg. 103)**: Take no share of the CPP basic exemption (CPP Regs. s. 5(3)). If
  expected annual remuneration from the employer (YTD + current pay/bonus + each later pay period listed at the current
  pay period's ordinary pay, Readings) is `$5,000` or less, federal tax is 10% (s. 103(1)(a)); otherwise s. 103(2)
  (bonus spread over the year's pays) or s. 103(3) (retroactive increase over `retroactivePayPeriods` against
  `previousGrossPay`). s. 103(3)'s rates are "of remuneration", a period's pay at each (s. 103(2) beside it says
  "regular remuneration paid ... in the pay period"): the pay's arrears and a lapse's benefit
  (`deductionsNotRecoveredBenefit`) are each paid once, so they're in neither the new rate (the pay without them) nor
  the previous (the previous gross pay with the pay's taxable benefits but the lapse's); the pay's own s. 102 amount
  takes them. Each rate is s. 100(3)'s after the enhanced CPP that CPP Regs. ss. 5(2) and 5.1 would deduct from a pay
  period's only payment at it on the year to date (what's left of the year's maximums, s. 5(8), and the pensionable
  earnings C2 is past, s. 5.1(3), each with every earlier payment of the year, a bonus's included), the new rate's as
  the previous rate's, whatever this payment's employer deducted, recovered with it or paid earlier in its period: like
  is compared with like, the difference the increase's alone (the alternative, the new rate after what this payment had
  deducted, taxes the increase on a CPP difference the rates don't have). Taken in the new rate, they would be taxed
  once more for each period the increase is retroactive for: weekly, $1,000 raised from $900 for 10 weeks, the
  increase's federal tax is $123.00 with a $50 benefit, not $186.00, and $123.00 with $900 of arrears, not $1,819.50.
  Ontario applies 5% if T4127 `A ≤ $5,000`, else T4127's bonus difference (`TB`), each floored at nil. A bonus paid
  alone in a period whose regular pay was paid on another day uses `payPeriodRegularRemuneration` (s. 103(2)(a)(i));
  without one, T4127 uses the most recent `I` (`mostRecentPay`) for Ontario while federal takes nil regular pay for s.
  103(2) (its expected year's later pay periods: Conventions, The rate of the later pay periods).
- **Arrears**: Missed regular pay paid in a later period is the remuneration of the period it's paid in under Reg.
  102(1) (not a bonus), insurable with the pay, counted once in expected annual remuneration. For the CPP it isn't
  ordinary remuneration: that is "the remuneration paid to an employee on a pay day in respect of employment in the
  relevant pay period", a pay period "the usual period for which an employee is paid on a pay day" (CPP Regs. s. 3), and
  arrears are paid on this pay day for employment in an earlier period. So they are no part of s. 5(1)'s qualifying
  payment, the period's A (its gross pay and taxable benefits), but s. 5(3)'s "portion ... that is not a qualifying
  payment", at the rates with no share of the basic exemption; a bonus or retroactive increase paid with them is in the
  same portion, one product to the cent. A pay under its share deducts nil under (2) and (3)'s whole beside it:
  bi-weekly 2026, $100 with $1,000 of arrears deducts $59.50, not ($1,100 − $134.61) × 5.95% = $57.44; a pay over its
  share moves a cent at most ($1,000 with $1,000: $51.49 + $59.50 = $110.99 either way). The missed period's share of
  the basic exemption goes unused, so a year with arrears deducts more than the Act's s. 8 measure of the year's
  contribution, by about that share × the rate a missed period, refunded on the employee's return as an overpayment
  ($17.36 in a case worked by hand). The employer has no such refund: s. 38(3.1) refunds only what it remitted past "the
  contributions for the year required of the employer under section 9", s. 9(1)(a) takes off the salary "such amount as
  or on account of the employee's basic exemption for the year as is prescribed", and what is prescribed is the
  Regulations' exemption of each pay period on the payments made (s. 5(2), (5); s. 10(1)(a)(i): "all amounts deducted as
  prescribed on account of the individual's basic exemption for the year"), which the employer matches payment by
  payment (Regulations s. 7). So the missed period's share, a part year's unused months and the pay periods' dropped
  cents are the employee's overpayment alone (s. 8(2) to (4) give the employee the year's exemption; s. 9 has no
  counterpart), s. 38(3.2) barring the rest; T4127 says the same ("you are not entitled to a refund of the employer's
  share of CPP if the employee works for you less than 12 months"). An independent reading, 2026-12-16; the alternative
  not taken reads "the basic exemption for the year" as s. 19's $3,500, which would refund the employer for every
  part-year employee. Two readings from the words alone reached this (2026-12-11). The alternatives not taken: the
  arrears in this period's A, which "in respect of employment in the relevant pay period" excludes; the arrears as the
  missed period's own ordinary remuneration with that period's unused share, which s. 5(2) excludes by deducting "from
  any qualifying payment of remuneration in a pay period", the period the payment is made in.
- **Taxable benefits and employer-paid RRSPs**: Non-cash `taxableBenefits` and `bonusNonCashBenefit` are pensionable and
  taxable (T4130) but not insurable (EI Regs. s. 2(3)(a)) and excluded from cash `netPay`. Employer-paid group RRSP
  contributions (`employerPaidRegisteredPlanContributions`, `bonusEmployerPaidRegisteredPlanContributions`) are non-cash
  benefits that also reduce taxable pay (`F`/`F3`) without reducing cash `netPay`, added to `employerCost` and reported
  under T4 code 40. Taxable benefits given with a pay are the period's ordinary remuneration (CPP Regs. s. 3), in s.
  5(2)'s A with its gross pay; a bonus's non-cash part is the bonus's, s. 5(3)'s. A lapse's benefit
  (`deductionsNotRecoveredBenefit`) isn't: it's the contribution owed on an earlier payment that the employer can no
  longer deduct (CPP Act s. 21(4)), paid the day that right ends, in respect of that payment's employment (or of no
  period's), not of the pay period it's reported with; given the A of the pay it's attached to, it would take a share of
  an exemption from a period it doesn't belong to. So it's s. 5(3)'s portion, one with the arrears, bonus or retroactive
  increase paid with it, and all of a pay of its own on the lapse day is (3)'s, the fixed point at a death with no cash
  following included: bi-weekly 2026, $100 with $1,000 of arrears and a $20 lapse deducts $1,020 × 5.95% = $60.69, not
  the $59.50 the benefit in the A would give. An independent reading of the Regulations and the Act reached this
  (2026-12-11); the alternative, the benefit as the period's ordinary remuneration because it's reported with its pay,
  reads "in respect of employment in the relevant pay period" as the period it's paid in.
- **Pay owed at death (`owedAtDeath`)**: Treated as arrears paid to the estate (s. 100(1) "employee" = recipient, so
  basic personal amounts only, no deceased TD1/F1/HD), pensionable in the death year within prorated CPP months (nil in
  a later year), as received at the death: none of it where those months don't cover the death (CPP Act s. 12(1)(a) to
  (d): before 18, in a month a disability excludes, under an election to stop, after 70), so neither its CPP nor, in an
  earlier pay's expected year (Reg. 106(1)), its enhanced CPP or CPP credit: the Act excludes income "received" then,
  and the estate's receipt stands for the deceased's at the death, whose income it is (ITA s. 70(1)(a), (2)). With no
  `dateOfDeath`, the CPP months given are taken to end with the death (s. 49(b)(ii)), so it's within them if the year
  has any, but for a pay whose own month a disability excludes. The alternative not taken, counting it whenever the year
  has CPP months, would put in a pay owed after an election to stop or the 70th birthday, income s. 12(1)(c), (d) leaves
  out. It's not insurable for EI (EI Regs. s. 2(1)(a)). For the CPP the pay says which period it's for: given as gross
  pay it's the period's own, paid on its pay day in respect of employment in it, so ordinary remuneration with the
  period's share; given as arrears (the projection's salary owed at the death, pay missed when due: `SalaryArrears`)
  it's an earlier period's, s. 5(3)'s like any arrears. "Paid to an employee" in the definition names whose remuneration
  it is, as the Act's s. 21(1) uses the same words for the duty to deduct, not who receives it; and a pay day is "the
  day on which remuneration ordinarily is paid", which a death doesn't end. So the estate's payment on the period's own
  pay day is ordinary remuneration with the period's full share; one on a later day, or for an earlier period, is s.
  5(3)'s (an independent reading, 2026-12-11; the alternative, none of a payment to the estate ordinary remuneration,
  reads the words as naming the recipient). Given as arrears, it leaves the missed period's share unused, so the year's
  CPP deducted exceeds the Act's s. 8 measure, the difference refunded on the deceased's return ($17.36 in a case worked
  by hand). Reported on the deceased's T4 for the year paid; tax withheld is credited on the deceased's death-year
  return (final or s. 70(2) rights-or-things return).

### CPP, EI, and CPT30 elections

- **CPP and EI per pay**: CPP uses CPP Regs. ss. 5/5.1 (basic exemption share on ordinary pay; minimum 1 cent when over
  exemption, s. 5(7); 27 bi-weekly or 53 weekly `payPeriodEnd` years add s. 5(6)'s adjustment); EI uses EI Regs. s. 3
  (minimum 1 cent on insurable earnings). Employer shares match employee CPP (CPP Act s. 9) and 1.4× employee EI (EI Act
  s. 68), per employer with no multi-employer refund.
- **A year of 27 or 53 pays (CPP Regs. s. 5(2), (6))**: s. 5(6)'s amount (the period's share less the year's exemption ÷
  27 or 53, cents dropped, at the rates, to the cent) is added to s. 5(2)'s figure for the pay period whatever that
  figure is, and only the sum is floored at nil: (2) is "subject to" (6), and (6) adds "for each pay period", where the
  Regulations floor a formula in terms when they mean to (s. 5.1(1): "when the result of the following formula exceeds
  zero") and condition one on the payment (s. 5(7): "If a payment ... exceeds"). So (2)'s negative figure is kept,
  rounded to the cent with a tie "to the higher of them" (toward nil), and a pay between the year's share and the
  period's ($129.62 to $134.61 bi-weekly) deducts the difference: $132 deducts −$0.16 + $0.30 = $0.14, as T4127's C
  ("0.0595 × [PI – ($3,500 / P)]", P 27) does, a cent apart now and then by its one rounding. Read apart, (2) floored
  first and (6) added to every pay would deduct $0.30 from a $10 pay; (6) added only to a pay over its share would
  deduct nothing from the $132. "The employee's basic exemption for the year" in (6)(a) is $3,500 for every employee:
  within s. 5 the employee's basic exemption is the unprorated share for the period paid by ((5)(a)(x): $3,500 for an
  employee paid annually), and (6)(b) subtracts (a)'s from (5)'s unprorated share, so (a) is its counterpart on the
  corrected divisor, not the person's months; the Act's s. 19 amount (prorated, as the Regulations' s. 3 uses "the
  person's basic exemption") would prorate twice for a part-year contributor, fewer pays each with a smaller share, and
  the employer can't know s. 19(d)'s figure at the pay. Under it a person reaching 18 in June 2026 with 27 pays of
  $2,000 would deduct $115.14 a pay, $1,611.96 over July to December's 14, against $111.29 and $1,558.06, s. 8(2)(a)'s
  measure being $1,561.88; T4127 has $3,500 too.
- **Two payments in one pay period (CPP Regs. s. 5(2))**: A is "the qualifying payment of remuneration for the pay
  period" and B "the employee's basic exemption in respect of the pay period", one of each a period, so the period is
  worked as a whole: a later payment made on a pay day already paid (a pay of its own for what lapses that day, or a
  second pay the request dates the same day, in the order given) deducts s. 5(2) and (6)'s figure on the period's
  ordinary remuneration to date (each payment's gross pay and taxable benefits, never a lapse's benefit, its arrears or
  bonus), less the same figure on the earlier payments' (the formula's, before s. 5(7)'s cent and s. 5(8)'s cap, which
  apply to each payment). (7)'s cent is each payment's own: "a payment of remuneration ... exceeds the amount of the
  employee's basic exemption for the pay period" holds the whole payment, a bonus with it, against (5)'s figure, never
  against what an earlier payment left of it, so a monthly $200 then $91.67 the same day deducts nil and nil where one
  payment of $291.67 deducts a cent (an independent reading of the words, 2026-12-11; the alternatives: the period's
  total held to the figure, or the payment to what is left of it, neither in "a payment" and "that payment"). The
  period's payments then deduct what one payment of their total would, to the cent: $132 then $2,000 in a 27-pay year
  $0.14 and $119.00, as $2,132 at once deducts $119.14; $10 then $2,000, nil and $111.89. In an ordinary year a first
  payment under its share leaves the rest of the share to the next, as before; one over it leaves the next its increment
  of the rounded figure, a cent from that payment's own rounding now and then. A bonus with either is s. 5(3)'s apart.
  Two pays of one pay day with different frequencies or days in the pay period are refused (on the later pay's field):
  one pay period has one length, so one B. A pay paid on another day than its pay period's pay day (a second regular
  salary of the period's frequency, paid on the 15th in the period whose pay day is the 30th) says so in `payDay`, that
  pay day: the pays whose period's pay day is one day (each its `payDay`, else its date) are that period's, in the order
  given, the first paid taking the share and the next what is left of it; its P is the pay day's schedule's. Both
  salaries are ordinary remuneration, "paid to an employee on a pay day in respect of employment in the relevant pay
  period" (s. 3), each of the one period it's paid for (an independent reading, 2026-12-14). The alternative not taken:
  each pay day a period of half the length, which reads "the usual period for which an employee is paid" as the gap
  between pay days rather than the period the employee is paid for. `payDay` is given only with a pay date, on a pay day
  (not `notOnPayDay`), at a frequency with pay days, in the pay's year, on or after the pay date and before the pay
  date's next date at its frequency (the period's start as far as the request can tell), reported on the field. A pay
  given no date is placed by the calculator, on a day that says nothing of its period, and keeps its own share.
- **Contributory months and CPT30**: Derived from `birthDate`, `dateOfDeath`, `disabledMonths` (s. 12(1)(b)),
  `cppStopped`, `cppElectedToStop` (effective next month, s. 12(1.1)(b); maximums prorated by months *before* the
  election month under ss. 17(b), 17.1(b), 19(b), docs/model/cpp.md), and `cppElectionRevoked` (CPT30 Part D, effective
  next month, s. 12(1.1)(c); maximums prorated by months after revocation through 70th birthday or death under ss.
  17(c), 17.1(c), 19(c)).
- **One-time payments and `notOnPayDay`**: A payment made while a regular salary is running is not ordinary remuneration
  (`notOnPayDay`: no basic exemption share, CPP Regs. s. 5(3); none of it is a qualifying payment, so it and a bonus
  paid with it are (3)'s one "portion ... that is not a qualifying payment", one product to the cent: $10 with a $10
  bonus deducts $20 × 5.95% = $1.19, not each part's $0.60). s. 5(7)'s cent holds it against (5)'s figure for the
  employee's pay period like any payment, so one too small for a cent of contribution deducts nil ($0.05: $0.002975);
  the alternative not taken, a payment off a pay day held against no exemption, would deduct a cent whatever its amount.
  A standalone payment uses `daysInPayPeriod` with basic exemption `max($3,500 × days / 365, $67.30)` (s. 5(5)(c)). Its
  date isn't a pay day, so it says nothing of the year's pay periods ("the usual period for which an employee is paid on
  a pay day", s. 3): its P (s. 5(6)'s "pay periods ending in a year", ITR s. 102(1)(c)'s "maximum number of such pay
  periods in that year") is counted on the schedule of the employee's pays on a pay day at its frequency, the latest
  given before it, else the first after, as `payPeriodEnd` is where given: bi-weekly pays from Jan 26, 26 (ending Jan 12
  to Dec 28), with a payment off a pay day on Mar 12, whose own date would count 27. With no pay on a pay day given at
  its frequency, its P is the frequency's (26, 52), as an undated pay's.
- **Pay periods (s. 5(5)(a), (b))**: each listed period's share is the year's $3,500 ÷ its pays, the third digit dropped
  (T4127 Table 6.1), weekly to annually and every four weeks (`QUADRI_WEEKLY`, 13: $269.23); an employee ordinarily paid
  only for 10 months in 22 payments (`TWENTY_TWO_A_YEAR`, $159.09), semi-monthly (`SEMI_MONTHLY_FOR_TEN_MONTHS`, 20,
  $175) or monthly (`MONTHLY_FOR_TEN_MONTHS`, 10, $350), each a frequency of its own as Schedule I and T4127 have them
  ("Other P = 10, 13, 22"), the tax's P its pays. Every four weeks has no s. 5(6) addition (it names 27 bi-weekly and 53
  weekly periods only), and its P is 13 even in a year with 14 pay days. An employee ordinarily paid by the hour or the
  day (`HOURLY`, `DAILY`, s. 5(5)(a)(i), (ii)): each pay is an hour's or a day's, its share $1.75 or $14.58, the $3,500
  over 2,000 hours or 240 days (CRA's daily pay period's 240); the tax's P is those, or `payPeriodsInYear` (T4127: "any
  other number of pay periods for the year"), which leaves the share as it is and takes no s. 5(6) addition. These five
  are payroll's alone: their pays have no dates a frequency gives (an hour's, a day's, a ten months' employee's months),
  so a plan's income, expense, transfer, debt, dividend or premium refuses them (`DatedFrequency`).

### Short pays, recoveries, and lapsed deductions

- When cash pay (gross + arrears + cash bonus) cannot cover all deductions, cash bears income tax first (`T + TB`), then
  CPP (`C`, then `C2`), then EI, then employee-directed deductions (`F2`, `U1`, `F`, `F3`, none if any source deduction
  is short). Explicit `*NotDeducted` fields record actual employer deductions; omitted lines are deducted whole if cash
  covers them (re-evaluating tax), else nil. Unwithheld tax is reported in `incomeTaxNotWithheld` (not recovered from
  resident employees); unrecovered CPP/EI are still remitted by the employer (CPP Act s. 21(2), EI Act s. 82(4)).
- **Recovery (CPP Act s. 21(4), EI Act s. 82(6))**: Within 12 months after the short pay (excluding the pay day,
  Interpretation Act s. 28(b)), a later cash pay from the same employer may recover at most one prior CPP amount and one
  prior EI amount (whole, oldest that fits first, CPP before EI). Recovered enhanced CPP reduces taxable pay under Reg.
  100(3)(e). Recovered prior-year EI amends that year's box 18 (`eiPremiumsRecoveredYearBefore`).
- **Lapse**: After 12 months (or upon the employee's death, since no payment after death is made to the employee),
  unrecovered CPP/EI becomes a non-cash taxable benefit (`deductionsNotRecoveredBenefit`, ITA s. 6(1)(a), T4 box 14/26
  and code 40), pensionable (CPP Regs. s. 5(3)'s portion, no share of the basic exemption) and non-insurable, attached
  to the next pay or a zero-cash pay on the lapse day. On death with no cash, its own required CPP lapses the same day
  and is solved to the least fixed point. A year with no cash pays and only lapses requires no withholding or CPP/EI
  (T4130).

### Remitting and Employer Health Tax

- **Federal source remittances (Reg. 108)**: Remitter type is set by the associated group's average monthly withholding
  two calendar years back (s. 108(1.2), including s. 108(1.3) business-property acquisitions): regular (15th of next
  month), threshold 1 accelerated (`≥ $25,000`: 25th / 10th), threshold 2 accelerated (`≥ $100,000`: 3rd business day
  after 7th/14th/21st/month-end). Quarterly remitting (s. 108(1.12): `< $3,000` in either of prior 2 years) requires
  opting in (`remitsQuarterly`), every remittance and return on time (`compliant`, true by default) and, if accelerated
  from year -2, also electing `precedingYearElection` (s. 108(1.11)). New employers (`newEmployerFrom`, s. 108(1.13))
  may remit quarterly while monthly withholding stays under `$1,000`. Ceasing business (`ceasedBusiness`, s. 108(2))
  accelerates unpaid remittances to 7 days after cessation. Due dates extend past federal holidays (`dueDate` vs.
  `paymentDate`, docs/model/conventions.md).
- **Ontario Employer Health Tax (EHT Act)**: Taxes annual Ontario remuneration (pays, bonuses, taxable benefits, and
  `otherRemuneration`) above the employer's exemption (`$1,000,000` through 2028; nil over `$5,000,000` threshold,
  prorated by `establishmentDays`, s. 2.1(2)/(7)) at 0.98%-1.95%. Associated eligible employers share one group
  exemption via Form 2262E (`groups`): an employer's exemption is the lesser of what the groups allocate it and its own
  (s. 2.1(4.0.1)); an allocation is nil where the group's remuneration is over its threshold (s. 2.1(4.0.3)), and where
  all the members are given, one over the group's total available (the highest single member's exemption, s. 2.1(4.0.2))
  is refused. Payroll over `$1,200,000` pays monthly instalments on the 15th of each following month (Reg. 319 s. 2):
  `P = (S - E) × R` (s. 3(4)), using `estimatedRemuneration` in the first two consecutive years subject to tax
  (`yearsSubjectToTax`) and `priorYearRemuneration` thereafter. Return and balance (or refund) are due March 15 (or 40
  days after `ceasedEstablishment`, s. 5(2), (11); Reg. 319 s. 3(2)), extended past Ontario holidays (not Saturdays, as
  ONT-TAXS online and banks remain open); any monthly instalment whose statutory due date falls after the return's due
  date (such as January 15 after an early-December cessation) is omitted so the unpaid tax is paid as the return's
  balance due.

### T4 slips and employee return

- Produces each employee's T4 (boxes 14, 16, 16A, 18, 20, 22, 24, 26, 28, 44, code 40), the employer's T4 Summary (lines
  16, 16A, 18, 19, 27, 27A), and a standalone T1 reconciliation (`t1`) claiming Schedule 8 CPP and T2204 EI
  credits/deductions and refunding excess CPP (line 44800) and EI (line 45000).

## Readings

- The wound-up employer's share classes (s. 88(1)): its parent is drawn from issued shares, so no class's
  `fairMarketValuePerShare` is read, and one left out is never asked.
- **Reg. 102 vs. T4127 / PDOC**: Federal withholding follows Reg. 102(1) and Schedule I (2007 unindexed ranges and
  personal-credit mid-points, e.g. `$15,537` for 2026's `$16,452` BPA, with no Canada employment amount), withholding
  ~$300-$400/year more than T4127/PDOC on mid-range salaries (reconciled on the T1). Under s. 100(1), personal credits
  are the *greater* of BPA and the TD1 claim, so a `$0` second-employer TD1 still receives BPA's mid-point within
  Schedule I (whereas s. 106(1) above Schedule I uses `$0`). Kept as written.
- **2025 federal lowest rate (14.5%)**: S.C. 2026, c. 2 amended ITA s. 117(2) to 14.5% for all of 2025 (14% from 2026),
  so all 2025 pays withhold at 14.5% regardless of date (unlike CRA's administrative 15% Jan-Jun / 14% Jul-Dec T4127
  split).
- **EI exemption of an owner's or a relative's salary (EI Act s. 5(2)(b), (i), (3))**: insurable employment does not
  include "(b) the employment of a person by a corporation if the person controls more than 40% of the voting shares of
  the corporation" nor "(i) employment if the employer and employee are not dealing with each other at arm's length". In
  the payroll calculator `eiExempt` is a given, each pay's own: the exclusion holds while its condition does, so an
  employee's pays may differ in it (box 28's EI exemption only where the year's pays have no insurable earnings, the
  year to date's insurable earnings as given, else its remuneration where the first pay's employment is insurable and
  nil where it isn't). In the projection, a salary from a plan corporation is exempt on each pay the person controls
  more than 40% of the corporation's voting shares on, from who holds what on the pay's day (the association request's
  holdings, `planning.shareholder.ExcludedEmployments`), from the day a holding changes. An independent reading
  (2026-12-14): the Act defines no "controls" and has no attribution or related-group rule for (b) (s. 5(3)(a) brings
  the Income Tax Act in "For the purposes of paragraph (2)(i)" alone), so a spouse's or a relative's shares are not the
  person's; "controls", not "owns", takes in all the voting shares a plan corporation the person controls holds (de
  jure: more than half its votes, counted the same way, through a chain; not a look-through fraction), and those of a
  trust of which the person is the only trustee acting on the day (who votes them; a beneficiary does not, nor one of
  several co-trustees, who act together; close: the plain meaning, no definition); a holder outside the plan counts for
  no one. "More than 40% of the voting shares" counts issued voting shares by number; exactly 40% is not excluded. Where
  a corporation's shareholders are listed with no holdings entered, each holds one share of one voting class (the
  association request's, `Associations`), so two listed spouses hold 50% each and (b) excludes both. (i) with s. 5(3):
  "the question of whether persons are not dealing with each other at arm's length shall be determined in accordance
  with the Income Tax Act", under which related persons are deemed not to deal at arm's length (ITA s. 251(1)(a)) and a
  corporation is related to "(i) a person who controls the corporation, if it is controlled by one person, (ii) a person
  who is a member of a related group that controls the corporation, or (iii) any person related to a person described
  in" those (s. 251(2)(b)), individuals by "blood relationship, marriage or common-law partnership or adoption"
  ((2)(a)); "if the employer is ... related to the employee, they are deemed to deal with each other at arm's length if
  the Minister of National Revenue is satisfied that ... they would have entered into a substantially similar contract
  of employment if they had been dealing with each other at arm's length" (s. 5(3)(b)). Two independent readings
  (2026-12-14): relatedness is worked out from the plan's facts, the individuals related to the payer on the pay's day
  as the association calculator has them (`Associations.relatedIndividualsOn`, from the day's holdings and the plan's
  family); the Minister's determination can't be derived from them, so it's a stated fact,
  `SalaryIncome.deemedAtArmsLength` (false: none obtained); without it a related person's employment is excluded. It
  doesn't reach (b), which has no deeming: a person controlling more than 40% is excluded whatever the Minister
  determined. `SalaryIncome.eiExempt`, ticked, exempts every pay: for a payer outside the plan, whose holdings and
  relationships the plan doesn't hold, and for persons not related who don't deal at arm's length in fact (ITA s.
  251(1)(c), a question of fact). The alternatives not taken: a related employee insurable by default (an implicit
  assumption that the Minister was satisfied, where the Act excludes the employment until the Minister is); the person's
  holding attributed from related persons for (b) (no provision brings it in for (b)); a corporation's shares counted in
  the fraction the person owns of it ("controls", where the controlled corporation votes them all); the exclusion
  decided once a year (the Act excludes the employment, not a year of it).
  (`projections/corporations/ei-excluded-over-forty-percent`.)
- **Reg. 103(1) `$5,000` expectation**: Evaluated at the payment date using the year to date, the pays listed before,
  the current pay/bonus, and each later pay period listed (its payments once; not a later payment of the current pay's
  own pay period) at the current pay period's ordinary pay in all (a later payment of a period takes its earlier
  payments' with its own, as s. 106(1) does; without arrears or a lapse's benefit; future raises or later bonuses are
  not foreseen): the same year Reg. 106(1) expects (How it works, Federal and Ontario withholding).
- **T2204 `$1` refund floor vs. EI Act s. 96**: EI Act s. 96 floors only s. 96(5)'s refund at `$1`, not s. 96(1)/(3)/(4)
  (unlike T2204 line 15); when s. 96(5)'s `$1` floor denies a refund, the unrefunded premium remains creditable on line
  31200 (ITA s. 118.7(a)).
- **Unrecovered CPP/EI on T4 and T1**: Required CPP (deducted or not) is deemed deducted once employer-paid (CPP Act ss.
  15(2), 15.1(2), 15.2(2)), so boxes 16/16A hold required CPP. EI has no such deeming: box 18 holds *deducted* EI only
  (plus in-year recoveries), line 31200 credits payable EI (box 18 + `eiPremiumsNotDeducted`), and line 45000 refunds
  only from box 18 (so an employee under `$2,000` whose EI was employer-paid gets the credit but no s. 96(4) refund).
- **EHT monthly instalments vs. Ontario web page**: EHT Act s. 3(1)/(4) requires monthly instalments from the month the
  exemption runs out whenever annual payroll exceeds `$1,200,000`, with no wait until cumulative payroll passes
  `$1,200,000` (unlike Ontario's 2021 web example, which relies on s. 7(1.1.1) interest relief). The engine follows the
  Act.
- **Reg. 108(1.2) divisor and s. 108(1.12)**: Months are calendar months in which *any* associated employer had a
  remittance required (each month counted once, max 12; nil months means no average, hence regular remitter). Quarterly
  remitting under s. 108(1.12) applies to either of the prior 2 years (CRA's page mentions only year -2) and requires
  `precedingYearElection` if accelerated from year -2.
- **EHT post-2024 groups (s. 2.1(0.1))**: Only employers eligible at any time in the year belong to an associated group;
  ineligible members contribute neither remuneration nor establishment days and cannot receive an allocation.
- **A self-employed person's second additional contribution beside a salary (CPP Act s. 10(1.2))**: the rate times "the
  amount by which the individual's contributory self-employed earnings for the year — not exceeding the individual's
  additional maximum pensionable earnings for the year — exceeds the individual's maximum pensionable earnings for the
  year, minus ... the individual's salary and wages, if any, on which a second additional contribution has been made":
  the self-employed earnings alone over the maximum, where s. 10(1)(b) and (1.1)(b) take the salary off the maximum and
  s. 8(2)(a.2) says "plus the employee's contributory self-employed earnings" where the two fill a band together. T1
  Schedule 8 Part 5's lines 31 to 42 measure the band the salary and the earnings reach together; the return's figure is
  the Act's (two independent readings, 2026-12-14). 2026, a $50,000 salary and $80,000 of self-employed earnings: 8% ×
  ($80,000 − $74,600) = $432.00, where the form has 8% × $10,400 = $832.00 (`PayrollDeductionOnReturnTest`). The words
  give odd results (a salary and earnings of $80,000 each: nil, the salary's $5,400 taken off the earnings' $5,400);
  kept as written. Lines 19 to 30 (the base and first additional) are the Act's.
- **Line 22200 beside a salary (ITA s. 60(e))**: "(i) 1/2 of the lesser of" the s. 10(1) contribution and its maximum,
  and "(ii) the lesser of" the s. 10(1.1) and (1.2) contributions and their maximum, whole. Schedule 8 Part 5 adds the
  additional contributions as two halves each rounded to the cent (lines 71 and 83, 84 and 87), a cent over the Act's on
  an odd cent; the return's line 22200 is the Act's: half of line 43 (line 80) and lines 44 and 45 whole, as Part 4's
  line 17 does. Line 45 of $431.99: $431.99, not $216.00 twice. No provision says how an employee's overpayment (Part 3
  line 24) that pays the self-employed contributions moves the deduction; the form's lines 73 to 87 take it, and the
  order they're rounded in is a convention (docs/model/conventions.md, A form's precision).
- **The salary a base or first additional contribution was made on (CPP Act ss. 15(1), 15.1(1))**: each the amounts
  "deducted as required ... on account of" that contribution, divided by its own rate. CPP Regs. s. 5(2) and (3) deduct
  the two as one amount, (A − B) × (C + D) rounded once, and T4 box 16 holds it whole; neither says what part of it is
  on account of each. Schedule 8 Part 5 line 20 divides it by the rates together (× 16.80672), which a split in the
  rates' proportion gives for each, the engine's; the alternative, the base and first additional rounded each on its own
  and each divided by its rate, moves lines 43 and 44 a cent apart at most, in opposite directions. The words don't
  settle it: the form's, a convention (docs/model/conventions.md, A form's precision).
- **The credit on a self-employed person's contributions (ITA s. 118.7 B(c))**: "the amount by which" the contributions
  payable on self-employed earnings exceed "the amount deductible under paragraph 60(e)", so line 31000 is the base
  contribution less the half s. 60(e)(i) deducts of it, that half written at the cent, half up: on an odd cent the
  deduction has it, and the credit and the deduction make the contributions. T1 Schedule 8 Part 4's line 15 (Part 5's
  line 70) writes one rounded half for both, a cent over ($4,356.01 of base contribution: $2,178.01 deducted and
  $2,178.00 credited, where the form has $2,178.01 twice; `PayrollDeductionOnReturnTest`). The province's credit on the
  same amount follows.

## Conventions

- **The rate of the later pay periods** (the coordinator's, 2026-12-16, pending the owner's review): s. 106(1) asks only
  what "may reasonably be expected", and a pay that isn't a pay period's regular pay has no rate of its own. So where
  the pay worked is a payment not made on a pay day (`notOnPayDay`: a one-time payment, a salary of a longer frequency
  paid for its own period), or a bonus paid alone with no regular pay with it, earlier in its pay period or given
  (`payPeriodRegularRemuneration`), each later pay period listed is expected at the most recent regular pay listed
  before it (its pay period's ordinary pay in all, deducting what that regular pay alone would), as T4127 takes "the
  most recent I" where "I = 0"; with none listed, at the year to date's most recent pay (`yearToDate.mostRecentPay`,
  deducting nothing directed); with neither, nil. A bonus paid alone with its period's regular pay given keeps that
  pay's rate. s. 103(1)'s `$5,000` test reads the same year. The alternatives: nil (the later pays left out, which
  expects too little of a year with pays to come); the payment itself as a rate (a one-time payment repeated each
  period). A later listed payment not made on a pay day isn't one of the later pay periods: it pays no pay period (s.
  102(1)(c), s. 106(1)(b)); a pay given no date is on its schedule.
- **The year to date in the year Reg. 106(1) expects**: the year to date is its payments as s. 100(3) left them: its
  remuneration (or, with none, its pensionable earnings) less its bonuses, less its registered plan contributions (or
  RPP contributions), support payments (`yearToDate.supportPayments`, s. 100(3)(d)), union dues and the enhanced CPP in
  its contributions (its CPP less the base part of it, the base part at the year's base share to the cent, and its
  second additional CPP, less its bonuses'); its pensionable earnings as given, and its insurable earnings as given
  (else its remuneration less its bonuses' non-cash part, where the first pay's employment is insurable), each with its
  bonuses'. The northern residents deduction (s. 100(3.1)) and a letter's reduction (F1) are taken off the expected year
  whole, the annual amounts the pay gives, whatever pays the year has or expects (the year to date doesn't say how many
  of its periods had them).
- **EI credit in a year whose exemption changes**: a pay's withholding takes the year's EI credit as its own premium ×
  the year's pay periods (T4127's method), at most the maximum, and nil on an exempt pay; an insurable pay after exempt
  ones (an owner's control falling to 40% or less in the year) so projects the credit as if the whole year were
  insurable, and an exempt pay after insurable ones none, though premiums were deducted. A convention: no provision
  sizes the credit a pay expects; the return's line 31200 takes what was deducted.
- **Short-pay priority and recovery order**: Cash pays tax → CPP (`C` then `C2`) → EI → directed deductions (`F2`, `U1`,
  `F`, `F3`; RPP is last of `F`/`F3` left undeducted). Recoveries run automatically whenever cash permits, oldest
  fitting amount first, CPP before EI (ties on one day: larger first, then request order). Lapsed benefits are listed by
  pay date.
- **Undated pays and YTD**: Undated pays sit on the 1st of month `⌊12k/P⌋ + 1`. YTD `remunerationByMonth` defaults to
  the first listed pay's month if omitted. Employer EI on YTD premiums is `1.4 × YTD EI` rounded once per employee.
- **PD7A**: Gross payroll is rounded to the nearest dollar, half up; employee count is those paid on each frequency's
  last pay day in the period.
- **Projection openings and defaults**: Omitted `payrollTaxBefore.yearsSubjectToTax` defaults, for a corporation paying
  remuneration in the plan's first year, to the two years before plan start (past the first two consecutive years);
  omitted `remittedBefore` leaves no prior average (regular remitter). Associated EHT exemption is allocated largest
  payroll first. Tax withheld on a post-death `owedAtDeath` salary in a later year is credited via reassessment on
  December 31 of the payment year.

## Rounding

- Standard form-line precision and running-total cent rounding: docs/model/conventions.md, A form's precision and
  Splitting an amount at the cent.
- Working figures (`WorkingMoney`) stay unrounded through T4127 annual factors (`A`, `K`s, `T1`-`T4`, `V1`-`V2`, `S`),
  Reg. 106 expected tax, Reg. 108(1.2) averages, and EHT day-prorated exemptions/thresholds. Per-pay CPP/CPP2 caps
  (`max × PM/12 - YTD`) round **down** to the cent (CPP Regs. ss. 5(8), 5.1(3), vs. T4127 half-up). Federal Reg. 102 tax
  rounds to the nearest 5 cents; Ontario `T2 / P`, Reg. 106, Reg. 103, CPP, EI, T4 boxes, Schedule 8/T2204, and EHT
  lines 2, 5, and instalments round to the cent, half up. Form 2262E total available exemption and PD7A gross payroll
  round to the dollar, half up.
- When pays deduct less CPP than required, Schedule 8 Part 3 line 9 splits box 16 using the form's `83.1933%` base share
  at the cent (the year's `actualBaseContributionShare`; from 2027 the 4.75% base rate over 5.75%, `82.6087%`, until
  CRA's 2027 form is out: docs/roadmap.md, Annual upkeep).

## Indexing and years

- Pre-first-stored-year refusal and standard unrounded indexing chains (YMPE, YAMPE, EI max insurable earnings, federal
  and Ontario tax brackets/credits): docs/model/conventions.md, Published and projected years.
- Fixed (not indexed): Schedule I ranges and mid-points, Reg. 103(1) `$5,000` / 10%, CPP `$3,500` basic exemption, Reg.
  108 remitter thresholds (`$1k`/`$3k`/`$25k`/`$100k`), and EHT rates and `$1.2M` / `$5M` thresholds.
- **EHT exemption (s. 2.1.1)**: `$1,000,000` through 2028; from 2029, indexed every 5 years from the prior unrounded
  amount by 5-year Ontario CPI ratio (`consumerPriceIndex` in `payroll-tax/on.json`, then `prices`, 12 months to Sept 30
  averaged to 3 decimals), ratio less 1 to 3 decimals, rounded to the nearest `$10,000`, half up.

## In the projection

- `CorporatePayrolls` / `PayrollRequests` runs one employer payroll year per plan corporation (including pre-start pays
  in the start year, whose pre-start tax is tracked in `taxWithheldBeforeStart`, unpaid remittances in
  `unpaidRemittances`, and pre-start EHT instalments in `payrollTaxInstalmentsBeforeStart`). Employee benefits without
  salary go in `otherRemuneration`; with salary, they spread evenly across pays via running-total cents.
- Salary a corporation couldn't pay when due is tracked per payer corporation by its own taxation year
  (`SalaryArrears`): each taxation year's last day accrues the salaries still unpaid, and later payments of earlier
  years' unpaid remuneration are passed to the corporate tax calculator so the s. 78(4) 180-day deadline is tested from
  that taxation year end.
- Regular-pay `bonusToId` bonuses run as standalone pays on their own date using the period's
  `payPeriodRegularRemuneration` (or `lastPayLastYear` in year 1); group RRSP bonuses set `bonusNonCashBenefit` and
  `bonusEmployerPaidRegisteredPlanContributions`. One-time non-bonus salaries set `notOnPayDay` during active regular
  salaries, else `daysInPayPeriod`. The employee's pay period is the most frequent regular salary's being paid at the
  time (CPP Regs. s. 3, "pay period"): a regular salary of the same employer at a longer frequency paid while a more
  frequent one is being paid (between two of its pays, or after last year's) is paid for its own longer period, so sets
  `notOnPayDay` too; paid where none is (a yearly salary in June, the monthly one starting in December), it's the usual
  period's, with its share of the basic exemption (`projections/corporations/salary-rrsp-pay-after-last`). Two or more
  regular salaries of one frequency from one employer, paid on different days, are one pay period's payments: the pay
  period is that of the salary whose pays fall latest in the cycle (a convention: the plan says nothing of which
  salary's day the employer pays the period on; the period's pay day is taken as its last payment's), the salary leaving
  the fewest of the others' pays with no pay day of its after them within one period, a tie going to the salary first
  paid latest in the year, then by its id, so the year never has more pay periods than its frequency's whatever the
  order the salaries are listed in (the first listed would make thirteen monthly periods of salaries on the 15th and the
  30th listed in that order: each 30th naming the next 15th, December's none). Each pay of another of that frequency
  names its pay day (`payDay`): that salary's next pay date after it, where one falls before the pay's own next date at
  its frequency; with none, its own period's. A pay owed at the death, into an RRSP or paid for its own longer period
  (`notOnPayDay`) names none.
- A pay of a plan corporation's salary is `eiExempt` where the salary is ticked, the person controls more than 40% of
  the corporation's voting shares on the pay's day, or the corporation is related to them that day and the salary isn't
  `deemedAtArmsLength` (Readings, EI exemption of an owner's or a relative's salary).
- `deductionsNotRecovered` carries forward per employer/employee; an EI recovery of the prior year
  (`eiPremiumsRecoveredYearBefore`) reassesses that year's T1 lines 31200 and 45000 and settles the difference with the
  recovery year's balance.
- Remitter history carries forward `remitted` by month across associated corporations (including s. 88(1) wind-ups under
  s. 108(1.3)); closing corporations set `ceasedBusiness`, `ceasedEstablishment`, and `establishmentDays`. EHT
  instalments, year-end balances, and line 7 refunds (negative remittances) are booked on their `paymentDate`s.

## Verification

- Meets docs/model/README.md, How each calculator is verified (`reference model`, outside-in audited, caller-wired):
  T4127, T4032-ON, T4001, and Ontario EHT published examples (`src/test/resources/published/payroll/`,
  `PayrollPublishedExamplesTest`, run on the calculator itself) and an isolated reference model
  (`payroll.specification`: `PayrollLaw`, `PayrollModel`, `PayrollYearModel`), one of the four kept.
- The model's comparison is the worked examples' test (docs/testing.md, Scenarios): a case worked by hand inside its
  scope is checked there, so the worked examples (`PayrollWorkedExamplesTest`) hold only what the model's requests never
  give, a one-time payment's days in the pay period (CPP Regulations s. 5(5)(c)). Validator refusals are held through
  the calculator itself (`PayrollValidationTest`), the T4's boxes 24 and 26 through the slip's form lines
  (`PayrollFormLinesTest`), and the endpoint keeps `invalid-fields` for the 400 error-response shape alongside its
  wire-contract snapshots: `wire-contract` (an accelerated remitter, the Employer Health Tax's group), `-recovered`
  (deductions carried into the year and recovered), `-lapsed` (a recovery's lapse into a benefit), `-instalments` (the
  health tax's instalments), `-quarterly` (a quarterly remitter) and `-associated-groups` (a group's total available
  exemption).
- Outside-in: the statutes' and forms' manifests (`tools/citations/manifests/`: the Income Tax Regulations' Part I, the
  CPP Act and Regulations, the EI Act, the EHT Act; the T4, the T4 Summary, PD7A, the EHT return, CPT30, the TD1 and
  T4127's factors) hold every provision and line to the code or to `scope/payroll.json`.
- In the projection every `PayrollRequest` and pay is built through `planning.business.PayrollYearRequests` (the
  household's pays, a corporation's year without them, the payroll calculator's from-plan request).
- Published-example caveats: T4032-ON federal figures use T4127 vs. Reg. 102 (`sourceMethod`) and line-by-line rounding
  (`sourceRounds`); T4001 Maria (2025 weekly) omits CPP Regs. s. 5(6)'s 53-week adjustment (`sourceDeparts`); Ontario's
  2021 EHT instalment example (`otherYear`, `sourceDeparts`) waits for `$1.2M` cumulative payroll vs. EHT Act s. 3(4).
  Published examples the calculator can't take (out of scope, none needed for a result the plan gives): T4127 and
  T4032-ON January 2026 year-to-date bonus method A, T4127 Option 2 (cumulative averaging), CPP2 scenario 2 and EI (move
  to Quebec), T4032-ON table look-ups (built at each range's mid-point, not Option 1), Ontario's associated- employer
  EHT examples past Boss Co's (a group's payroll, part-year employers), and T4001's irregular-interval commission
  example (no TD1X example is published). Upkeep and watches: docs/roadmap.md, Annual upkeep.
