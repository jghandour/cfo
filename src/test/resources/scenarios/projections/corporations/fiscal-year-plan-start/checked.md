Checked by hand (2026-12-10) from ITA ss. 125(1.1), 157(1.1), 248(1) "balance-due day", 249(1)(a), (1.1), and Taxation
Act, 2007 (Ontario) ss. 31(4), 116(1).

The plan starts 2026-09-01. HoldCo (`taxYearEnd: --06-30`) has already ended its 2026 taxation year on 2026-06-30 before
the plan starts, so `opening` holds the 2026-06-30 return ($100,000 taxable income, $9,000 federal tax, $3,200
provincial tax, $2,000 tax owing, SBD claimed, $10,000 GRIP, $5,000 NERDTOH, $20,000 CDA, plus `precedingCalendarYear`
for 2025's grind figures), and `beforeStart` holds July 1 to August 31, 2026 ($20,000 business income, $2,000 expenses =
$18,000 net).

## 2026 calendar year

- HoldCo has no taxation year ending on or after 2026-09-01 in 2026, so `years[0].corporations` has no HoldCo row; its
  open year `2026-07-01` to `2027-06-30` is valued at December 31, 2026 for household net worth.

## HoldCo 2027 (`2026-07-01` to `2027-06-30`, 365 days)

- **Income:** `beforeStart` net $18,000 + 303/365 of $120,000/year active business income from 2026-09-01 to 2027-06-30
  ($99,616.44) = $117,616.44 -> $117,616 taxable income.
- **Tax (all days from July 1, 2026 — Ontario small business rate 2.2%, SBD 9.3%):**
  - Federal: 38% ($44,694) - 10% ($11,762) - 19% SBD ($22,347) = $10,585.
  - Ontario: 11.5% ($13,526) - 9.3% SBD ($10,938) = $2,588.
  - Total tax = $13,173.
- **Instalments & balance (s. 157(1.1); TA 2007 s. 116(1)):** current-year Ontario tax ($2,588) is at or below the
  $3,000 threshold, so no provincial instalments are due; federal tax ($10,585) and prior-year federal tax ($9,000) both
  exceed $3,000, giving 4 quarterly federal instalments of $9,000 / 4 = $2,250 (due 2026-09-30 -> holiday 2026-10-01,
  2026-12-31, 2027-03-31, 2027-06-30). Balance = $13,173 - $9,000 = $4,173, due 2027-08-30.
- **Cash:** $100,000 opening + $99,616.44 plan-period income - $2,000 opening tax owing - $9,000 instalments =
  $188,616.44 closing. Opening pools ($10,000 GRIP, $5,000 NERDTOH, $20,000 CDA) carry unchanged.
