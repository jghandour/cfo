Checked by hand (2026-12-10) from ITA ss. 89(1), 125(1.1), 129(1), (3), 157(1), 248(1) "balance-due day", 249(1)(a),
Taxation Act, 2007 (Ontario) s. 31(4), and ITR s. 205(1).

Alex (sole shareholder) draws $5,000/month living expenses from HoldCo (`taxYearEnd: --06-30`). HoldCo starts 2026-01-01
with $500,000 cash, $600,000/year active business income, and opening balances for its year ended 2025-06-30 ($100,000
taxable income, SBD claimed, $30,000 GRIP, $11,500 NERDTOH). Drawdown order: NERDTOH, GRIP, non-eligible.

## HoldCo 2026 (`2025-07-01` to `2026-06-30`, 365 days)

- **Dividends by fiscal year:** Jan–Jun 2026 living draws (6 x $5,000 = $30,000) are paid inside this taxation year as
  non-eligible dividends, draining opening NERDTOH: dividend refund = min($11,500, $30,000 x 38 1/3%) = $11,500 (s.
  129(1)(a)(ii)). Closing NERDTOH = $0.
- **Tax (all days before July 1, 2026 — Ontario small business rate 3.2%, SBD 8.3%):**
  - Taxable income = $600,000; business limit = $500,000; full-rate active income = $100,000.
  - Federal: 9% x $500,000 ($45,000) + 15% x $100,000 ($15,000) = $60,000.
  - Ontario: 3.2% x $500,000 ($16,000) + 11.5% x $100,000 ($11,500) = $27,500.
  - Total tax = $87,500; balance after $11,500 dividend refund = $76,000, due 2026-08-30 (2 months, Sunday -> paid
    2026-08-31; s. 248(1) "balance-due day" (d)(i)(C)(I): `opening.businessLimit` is omitted, so the prior-year
    taxable-income-within-business-limit test is not shown).
- **GRIP (s. 89(1)):** opening $30,000 + 72% x $100,000 ($72,000) = $102,000 closing, available on July 1, 2026.

## HoldCo 2027 (`2026-07-01` to `2027-06-30`, 365 days)

- **Dividends by fiscal year:** once NERDTOH is empty on June 30, 2026, Jul–Dec 2026 living draws (6 x $5,000 = $30,000)
  and Jan–Jun 2027 draws (6 x $5,000 + $868.67 for Alex's 2026 personal tax due April 30 = $30,868.67) are paid as
  eligible dividends from the $102,000 GRIP: fiscal-year total = $60,868.67. Under s. 89(1) "general rate income pool",
  eligible dividends paid in a year reduce the following year's GRIP (variable G), so 2027 closing GRIP = $102,000 +
  $72,000 = $174,000.
- **Tax (all days from July 1, 2026 — Ontario small business rate 2.2%, SBD 9.3%):**
  - Federal = $60,000; Ontario = 2.2% x $500,000 ($11,000) + 11.5% x $100,000 ($11,500) = $22,500; total = $82,500.
  - Monthly instalments (s. 157(1)(a), prior-year tax $87,500, taxable income > $500,000 so monthly): 12 x $7,291.67
    starting 2026-07-31 ($87,500.04 paid); balance = -$5,000.04 refund due 2027-08-30 (2 months: prior-year taxable
    income $600,000 > $500,000 business limit).

## Alex's calendar-year T5s (ITR s. 205(1))

- **2026:** $30,000 non-eligible (Jan–Jun, HoldCo's 2026 fiscal year) + $30,000 eligible (Jul–Dec, HoldCo's 2027 fiscal
  year) = $60,000 total; personal tax = $868.67.
- **2027:** $30,868.67 eligible (Jan–Jun, HoldCo's 2027 fiscal year) + $30,750.00 eligible (Jul–Dec, HoldCo's 2028
  fiscal year, including $750 personal tax) = $61,618.67 eligible total.
