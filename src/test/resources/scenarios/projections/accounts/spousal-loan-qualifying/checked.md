Checked by hand when added (2026-12-02), worked from the Act and the projection's flow/reinvestment calendar.

On January 1, 2026 Alex lends Sam (his spouse) $100,000 at 3%, the prescribed rate in effect on that date
(`reference/tax/prescribed-rates.json`, Reg. 4301(c), ITA s. 74.5(2)(a)(i)), from Alex's chequing account into Sam's
non-registered investment account holding XEQT (10% total return, 5% annual interest reinvested, no inflation). Annual
loan interest is settled December 31 from `sam-chequing` ($20,000 opening) into `chequing` (meeting s. 74.5(2)(b)'s
within-30-days condition). On January 1, 2027 Sam sells $55,000 of XEQT to `sam-chequing`. On January 1, 2028 Sam repays
$50,000 of loan principal from `sam-chequing` to `chequing`. Both die on December 31, 2028 (`lifeExpectancy`: 42 from
1986-01-01; Alex listed first, so Sam's account has no surviving spouse for a s. 70(6) rollover). Because the household
has low 2026–2027 net income, Alex receives GST/OTB sales tax credits into `chequing` in 2027 ($823) and 2028 ($1,646),
putting sub-period distribution reinvestment dates on those benefit dates (`Portfolio` pro-rates 5% interest at each
period end, differing from a single December 31 reinvestment by $0.01).

- 2026:
  - Loan opens at $0, advances $100,000 on January 1, closes at $100,000.
  - `sam-broker` grows 10% to $110,000; 5% interest ($5,000.00) is reinvested, raising ACB to $105,000. Reinvested
    income is Sam's own (`Funders`: 21/22 loan, 1/22 Sam).
  - December 31 interest: `$100,000 * 3% * 365 / 365 = $3,000.00` moved from `sam-chequing` ($20,000 -> $17,000) to
    `chequing` ($3,000).
  - Under s. 74.5(2), s. 74.1(1) does not attribute the $5,000 investment interest: Alex includes $3,000.00 loan
    interest (s. 12(1)(c), line 12100) and $0 carrying charges; Sam reports $5,000.00 investment interest (line 12100)
    and deducts $3,000.00 carrying charges (s. 20(1)(c)(i), line 22100). `qualifies` is true.
- 2027:
  - January 1: Sam sells $55,000 of XEQT (half of $110,000; cost base $52,500) to `sam-chequing` (`annualReturnRate`: 0,
    non-income-earning cash; `$17,000 -> $72,000`), realizing a $2,500.00 capital gain. `sam-broker` retains $55,000
    ($52,500 cost), so only half ($50,000) of the $100,000 borrowed principal remains in income-earning taxable property
    for s. 20(1)(c)(i).
  - Sub-period growth across the benefit dates grows `sam-broker` to $60,500.00 ($2,749.99 reinvested interest +
    $2,750.01 unrealized growth, ACB $55,249.99).
  - December 31 interest: `$100,000 * 3% * 365 / 365 = $3,000.00` paid (`sam-chequing` $72,000 -> $69,000; `chequing`
    closes at $6,823 including $823 sales tax credits).
  - Under s. 74.5(2), neither s. 74.1(1) nor s. 74.2(1) applies: Alex includes the full $3,000.00 interest (s. 12(1)(c),
    line 12100) and $0 capital gains; Sam reports $2,749.99 interest (line 12100), $2,500.00 capital gain (Schedule 3
    line 13200; $1,250.00 taxable), and $1,500.00 carrying charges (line 22100, s. 20(1)(c)(i) on the $50,000 remaining
    in `sam-broker`). `qualifies` is true.
- 2028 (leap year, 366 days):
  - January 1: Sam repays $50,000 principal from `sam-chequing` ($69,000 -> $19,000) to `chequing`. Loan balance is
    $50,000 all year while $50,000 remains invested in `sam-broker` (100% of remaining debt in income-earning property).
  - Full-year growth: `sam-broker` closes at $66,550.01 ($3,025.00 interest reinvested, $3,025.01 growth, pre-death ACB
    $58,274.99).
  - December 31 interest: `$50,000 * 3% * 366 / 366 = $1,500.00` paid (`sam-chequing` $19,000 -> $17,500; `chequing`
    closes at $59,969 including $1,646 sales tax credits).
  - December 31 deemed disposition at Sam's death (s. 70(5)): value $66,550.01 less ACB $58,274.99 = $8,275.02 capital
    gain. Because s. 74.5(2) remains satisfied, it stays on Sam's final return: Alex reports $1,500.00 interest (line
    12100) and $0 capital gains; Sam reports $3,025.00 interest (line 12100), $8,275.02 capital gain (Schedule 3 line
           13200; $4,137.51 taxable), and $1,500.00 carrying charges (line 22100). `qualifies` is true.

Updated for 2027 reference data (2026-12-21):
`years[year=2027].household.taxes.p2.nominal.income.interestAndInvestmentIncome` 2749.99 -> 2750.01;
`years[year=2028].household.taxes.p2.nominal.income.sharesGainOrLoss` 8275.02 -> 8274.98.
