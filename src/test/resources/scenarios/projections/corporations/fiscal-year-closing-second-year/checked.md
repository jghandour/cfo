Checked by hand (2026-12-10) from ITA ss. 89(1), 123.3, 125(1.1), (3), (5)(a), (5)(b), (5.1)(b), 248(1) "balance-due
day" (d)(i)(C)(II), 249(1.1), and Taxation Act, 2007 (Ontario) s. 31(4), (5.4)(a), (5.4)(b), (5.5.1).

Alex wholly owns OpCo (`taxYearEnd: --06-30`, $200,000/year active business income, closes `2027-09-30`) and HoldCo
(`taxYearEnd: --12-31`, $300,000/year active business income plus $1,400,000 savings at 5% interest). Both are
associated under s. 256(1)(b). Closing OpCo on 2027-09-30 gives OpCo two taxation years ending in calendar year 2027
(`earlierYear` `2026-07-01` to `2027-06-30` and outer row `2027-07-01` to `2027-09-30`, 92 days).

## 2026 calendar year

- Schedule 23 allocates 40% ($200,000) to OpCo and 60% ($300,000) to HoldCo (group AAII for 2025 = $0).
- **OpCo (`2025-07-01` to `2026-06-30`, Ontario small business rate 3.2%):** 12.2% x $200,000 = $24,400. Opening prior-
  year group taxable income ($0) <= business limit, so 3-month balance-due day: 2026-09-30 (holiday -> 2026-10-01).
- **HoldCo (`2026-01-01` to `2026-12-31`):** $300,000 active + $70,000 interest = $370,000 taxable income.
  - Federal: 38% ($140,600) - 10% ($37,000) - 19% SBD on $300,000 ($57,000) + 10 2/3% ART on $70,000 ($7,467) = $54,067.
  - Ontario: 11.5% ($42,550) - prorated SBD (181/365 x 8.3% + 184/365 x 9.3% on $300,000 = $12,348 + $14,065 = $26,413)
    = $16,137.
  - Total = $70,204; group 2026 AAII = $70,000.

## 2027 calendar year (passive-income grind + two taxation years for OpCo)

- **Federal passive-income grind (s. 125(5.1)(b)):** prior calendar year (2026) group AAII = $70,000 -> grind = 5 x
  ($70,000 - $50,000) = $100,000 (20% reduction of the $500,000 limit). Ontario does not parallel the passive-income
  grind (TA 2007 s. 31(5.5.1)).
- **OpCo Year 1 (`earlierYear`, `2026-07-01` to `2027-06-30`, 365 days):** Schedule 23 share 40% ($200,000), ground by
  20% to $160,000 federally; Ontario business limit stays $200,000.
  - Federal: 9% x $160,000 ($14,400) + 15% x $40,000 ($6,000) = $20,400; GRIP addition = 72% x $40,000 = $28,800.
  - Ontario (2.2% SBD rate): 2.2% x $200,000 = $4,400.
  - Total = $24,800; prior-year combined taxable income ($570,000) > combined limits ($500,000), so 2-month balance-due
    day: 2027-08-30.
- **OpCo Year 2 (outer row, `2027-07-01` to `2027-09-30`, 92 days):**
  - Active business income = $200,000 x 92/365 = $50,410.96 -> $50,411.
  - Federal business limit (s. 125(5)(a), (5)(b), (5.1)(b)): lesser of Year 1's unground limit ($200,000) and Schedule
    23 ($200,000) = $200,000, reduced by 20% passive grind to $160,000, prorated 92/365 -> round($160,000 x 92/365) =
    $40,329. Full-rate income = $50,411 - $40,329 = $10,082.
  - Ontario business limit (TA 2007 s. 31(5.4)(a), (b)): $200,000 x 92/365 = $50,411 (covers all $50,411).
  - Federal: 38% ($19,156) - 10% ($5,041) - 19% SBD on $40,329 ($7,663) - 13% GTR on $10,082 ($1,311) = $5,141.
  - Ontario: 11.5% ($5,797) - 9.3% SBD on $50,411 ($4,688) = $1,109.
  - Total = $6,250; GRIP addition = 72% x $10,082 = $7,259 -> closing GRIP = $28,800 + $7,259 = $36,059 (paid out on
    winding up as $36,059 eligible + $358,080.04 non-eligible = $394,139.04); group current-year taxable income
    ($50,411 + $373,500 = $423,911 <= $500,000) qualifies for quarterly instalments (s. 157(1.2)(a), (1.3)(b): 1 quarter
    of $5,100 due 2027-09-30 -> holiday 2027-10-01); balance due 2027-11-30 (2 months).
- **HoldCo (`2027-01-01` to `2027-12-31`):** $300,000 active + $73,500 interest (5% x $1,470,000) = $373,500 taxable
  income; Schedule 23 share 60% ($300,000), ground federally by 20% to $240,000 (Ontario stays $300,000).
  - Federal: 38% ($141,930) - 10% ($37,350) - 19% SBD on $240,000 ($45,600) + 10 2/3% ART on $73,500 ($7,840) - 13% GTR
    on $60,000 ($7,800) = $59,020; GRIP addition = 72% x $60,000 = $43,200.
  - Ontario: 11.5% ($42,953) - 9.3% SBD on $300,000 ($27,900) = $15,053.
  - Total = $74,073.
