Checked by hand (2026-12-10) from ITA ss. 38(a), 83(2), 89(1) "capital dividend account", 123.3, 129(3), 248(1)
"balance-due day", and Taxation Act, 2007 (Ontario) s. 29.

HoldCo (`taxYearEnd: --06-30`) starts 2026-01-01 with $10,000 cash and a $400,000 portfolio (ACB $200,000), with
`realizeGains` of $50,000 ending `2026-06-30`. On 2026-07-01 HoldCo pays Alex a scheduled $10,000 capital dividend. On
2026-08-15 Alex has a $20,000 expense funded from HoldCo (drawdown order: CDA, then non-eligible).

## HoldCo 2026 (`2025-07-01` to `2026-06-30`)

- **Planned gain on 2026-06-30:** plan starts 2026-01-01 (181/365 of the fiscal year), so `realizeGains` realizes
  $50,000 x 181/365 = $24,794.52 on 2026-06-30, stepping ACB up to $224,794.52 (leaving $175,205.48 unrealized gain on
  $400,000 FMV, a 43.80137% gain ratio).
- **CDA (s. 89(1)):** non-taxable half = $12,397.26 carried across the June 30 year end.
- **Tax:** taxable capital gain = $12,397.26 -> $12,398 taxable income; federal 38.67% = $4,793 (38% - 10% + 10 2/3%),
  Ontario 11.5% = $1,426; total = $6,219, due 2026-08-30 (Sunday -> paid 2026-08-31).

## HoldCo 2027 (`2026-07-01` to `2027-06-30`)

- **July 1, 2026 capital dividend:** $10,000 paid from $10,000 cash and $12,397.26 carried CDA, leaving $0 cash and
  $2,397.26 CDA in HoldCo, and $10,000 cash in Alex's chequing.
- **August 15, 2026 draw (same-day CDA quote):** Alex already holds $10,000 in chequing, so Alex draws $10,000 from
  HoldCo to meet the $20,000 expense. With $0 cash, HoldCo sells $10,000 of investments on 2026-08-15, realizing a
  same-day capital gain of $10,000 x ($175,205.48 / $400,000) = $4,380.14 -> same-day CDA addition of $2,190.07.
  - CDA available on 2026-08-15 = $2,397.26 + $2,190.07 = $4,587.33, elected as a capital dividend (s. 83(2)); the
    remaining $5,412.67 is paid as a non-eligible dividend.
  - Total 2027 fiscal-year dividends (and Alex's 2026 T5): $14,587.33 capital ($10,000.00 + $4,587.33) + $5,412.67
    non-eligible = $20,000.00.
- **August 31, 2026 tax payment sale:** HoldCo sells $6,219 of investments to pay its 2026 tax balance, realizing a
  capital gain of $6,219 x 43.80137% = $2,724.01 -> CDA addition $1,362.01.
- **2027 totals:** total capital gain = $4,380.14 + $2,724.01 = $7,104.15; taxable capital gain = $3,552; total tax =
  $1,782 (federal $1,374 = $1,350 - $355 + $379, Ontario $408); closing CDA = $12,397.26 + $3,552.08 - $14,587.33 =
  $1,362.01.
