Checked by hand when added (2026-12-02), worked from the Act and the projection's flow/reinvestment calendar.

On January 1, 2026 Alex lends Sam (his spouse) $100,000 at 3% (2026 Q1 prescribed rate, Reg. 4301(c)) into Sam's
non-registered account (`sam-broker`) holding XEQT (10% annual return, 5% annual interest reinvested, no inflation).
Annual interest is paid on time in 2026, **missed in 2027** (`missedInterestYears: [2027]`), and **paid on time again in
2028** ($3,000 on December 31). On January 1, 2028 Sam sells half of `sam-broker` ($60,500) to `sam-chequing`. Both die
December 31, 2028 (Alex listed first, so `sam-broker` undergoes s. 70(5) deemed disposition on Sam's final return).
Because 2026–2027 net incomes are below the benefit thresholds, Alex receives GST/OTB credits into `chequing` in 2027
($823) and 2028 ($1,646), placing intermediate distribution reinvestment dates on those payment dates (`Funders` credits
each sub-period's reinvested interest to Sam's own share before the next sub-period's interest accrues).

- 2026 (qualifying):
  - January 1: $100,000 lent from `chequing` to `sam-broker` (`cost = $100,000`).
  - Growth: value $110,000.00; 5% interest = $5,000.00 reinvested, ACB = $105,000.00. End-of-year shares in
    `sam-broker`: loan = 21/22, Sam own = 1/22.
  - December 31 interest: $3,000.00 paid (`sam-chequing` $20,000 -> $17,000).
  - `qualifies` is true: Alex reports $3,000.00 interest (line 12100); Sam reports $5,000.00 interest (line 12100) and
    $3,000.00 carrying charges (line 22100).
- 2027 (missed interest — s. 74.5(2)(b) fails):
  - Growth across 2027's benefit-date sub-periods: value reaches $121,000.01 (`$5,500.00` interest reinvested, ACB
    `$110,500.00`, `$5,500.01` unrealized growth).
  - Each sub-period's reinvested distribution increases Sam's own unattributed secondary-income share (from 4.55% at
    January 1 to 8.68% by December 31), so across the year's periods Alex is attributed **$5,161.08** under s. 74.1(1)
    and Sam keeps **$338.92** (`$5,161.08 + $338.92 = $5,500.00`).
  - December 31 interest: $0 paid (`sam-chequing` remains $17,000; `chequing` closes at $3,823). `qualifies` is false;
    both have $0 loan interest or carrying charges.
- 2028 (interest resumed, but permanently disqualified under s. 74.5(2)(c)):
  - Even though 2028 interest ($3,000.00) is paid on time, missing 2027 fails s. 74.5(2)(c) ("each taxation year
    preceding the particular year"), so `qualifies` remains false permanently.
  - January 1 sale: $60,500.00 sold (of $121,000.01; cost = $55,250.00) to `sam-chequing` ($17,000 -> $77,500),
    realizing a $5,250.00 gain.
  - Full-year growth on remaining $60,500.01 closes at $66,550.02 ($3,025.00 interest reinvested, $3,025.01 growth,
    pre-death ACB $58,275.00).
  - Investment interest ($3,025.00): **$2,698.34** attributes to Alex under s. 74.1(1) plus **$3,000.00** loan interest
    included under s. 12(1)(c) = **$5,698.34** on Alex's line 12100; **$326.66** secondary income stays Sam's
    (`$2,698.34
    + $326.66 = $3,025.00`).
  - Loan carrying charge deduction: moving $60,500.00 (half of $121,000.01) to 0%-yield `sam-chequing` leaves $50,000.00
    of borrowed principal in `sam-broker`, capping s. 20(1)(c)(i) deductible interest at $1,500.00 (attributed to Alex
    under s. 74.1(1): `carryingCharges`: $1,500.00 on Alex, $0 on Sam; loan's `interestDeductible`: $0).
  - December 31 deemed disposition at Sam's death (s. 70(5)): gain = $66,550.02 - $58,275.00 = $8,275.02, making total
    2028 realized + death capital gains **$13,525.02**: **$11,964.11** attributed to Alex under s. 74.2(1) ($5,982.06
    taxable) and **$1,560.91** secondary-income share retained by Sam ($780.46 taxable; `$11,964.11 + $1,560.91 =
    $13,525.02`). `sam-chequing` closes at $74,500; `chequing` closes at $8,469.

Updated for 2027 reference data (2026-12-21):
`years[year=2027].household.taxes.p1.nominal.income.interestAndInvestmentIncome` 5161.08 -> 5161.85;
`years[year=2027].household.taxes.p2.nominal.income.interestAndInvestmentIncome` 338.92 -> 338.15;
`years[year=2028].household.taxes.p1.nominal.income.interestAndInvestmentIncome` 5698.34 -> 5698.57;
`years[year=2028].household.taxes.p1.nominal.income.sharesGainOrLoss` 11964.11 -> 11964.19;
`years[year=2028].household.taxes.p2.nominal.income.sharesGainOrLoss` 1560.91 -> 1560.8.
