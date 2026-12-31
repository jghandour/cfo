Checked by hand (2026-12-10) from ITA ss. 89(1), 125(1.1), (3), 248(1) "balance-due day", 249(1.1), 256(1), and Taxation
Act, 2007 (Ontario) s. 31(4), (5.3).

Alex wholly owns HoldCo (`taxYearEnd: --06-30`, $300,000/year active business income) and OpCo (`taxYearEnd: --12-31`,
$400,000/year active business income). Both are associated under s. 256(1)(b) and share one $500,000 business limit for
their taxation years ending in each calendar year (Schedule 23, s. 125(3), s. 249(1.1)).

## 2026 calendar year

- **Schedule 23 agreement (`LEAST_TAX`):** in 2026, OpCo's calendar year straddles the July 1, 2026 Ontario SBD rate
  increase (181 days at 8.3%, 184 days at 9.3%, blended 8.8041%), while HoldCo's year ended 2026-06-30 is wholly at
  8.3%. Allocating 80% ($400,000) to OpCo and 20% ($100,000) to HoldCo minimizes the group's combined tax.
- **HoldCo (`2025-07-01` to `2026-06-30`, Ontario small business rate 3.2%):**
  - Federal: 9% x $100,000 ($9,000) + 15% x $200,000 ($30,000) = $39,000.
  - Ontario: 3.2% x $100,000 ($3,200) + 11.5% x $200,000 ($23,000) = $26,200.
  - Total = $65,200; GRIP addition = 72% x $200,000 = $144,000; balance due 2026-09-30 (3 months, holiday ->
    2026-10-01).
- **OpCo (`2026-01-01` to `2026-12-31`, prorated Ontario SBD):**
  - Federal: 9% x $400,000 = $36,000.
  - Ontario: basic 11.5% ($46,000) - SBD (round($400,000 x 8.3% x 181/365) = $16,464 + round($400,000 x 9.3% x 184/365)
    = $18,753 = $35,217) = $10,783.
  - Total = $46,783; balance due 2027-03-31 (3 months).

## 2027 calendar year

- **Schedule 23 agreement:** OpCo 80% ($400,000), HoldCo 20% ($100,000). Both years lie wholly after July 1, 2026
  (Ontario small business rate 2.2%).
- **HoldCo (`2026-07-01` to `2027-06-30`):** Federal $39,000 + Ontario (2.2% x $100,000 + 11.5% x $200,000 = $25,200) =
  $64,200; closing GRIP = $288,000. Prior-year combined taxable income ($700,000) exceeded combined business limits
  ($500,000), so balance due moves to 2 months (2027-08-30; s. 248(1)(d)(i)(C)(II)).
- **OpCo (`2027-01-01` to `2027-12-31`):** Federal $36,000 + Ontario (2.2% x $400,000 = $8,800) = $44,800; balance due
  2028-02-29 (2 months, leap year).
