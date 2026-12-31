Checked by hand (2026-12-10) from ITA ss. 70(5), 84(2), 88(2), 123.3, 125(1.1), (5)(b), 129(1), (3), 164(6), 249(1)(a),
and Taxation Act, 2007 (Ontario) s. 31(4), (5.4)(b).

Sam (sole shareholder of HoldCo, `taxYearEnd: --06-30`) dies on `2027-12-31` (age 61), midway through HoldCo's
`2027-07-01` to `2028-06-30` taxation year. HoldCo starts 2026-01-01 with $100,000 cash, a $300,000 portfolio (ACB
$100,000, $200,000 unrealized gain), and $600,000/year active business income. Default
`corporationsWoundUpDaysAfterLastDeath` is 1, so the estate winds HoldCo up on `2028-01-01`.

## Closed fiscal years

- **2026 (`2025-07-01` to `2026-06-30`, Ontario small business rate 3.2%):** taxable income $600,000; business limit
  $500,000; Federal $60,000 + Ontario $27,500 = $87,500 (paid 2026-08-31); GRIP addition $72,000. Cash on 2026-06-30:
  $100,000 + 181/365 x $600,000 ($297,534.25) = $397,534.25.
- **2027 (`2026-07-01` to `2027-06-30`, Ontario small business rate 2.2%):** Federal $60,000 + Ontario $22,500 =
  $82,500; 12 monthly instalments of $7,291.67 ($87,500.04) give a -$5,000.04 refund paid 2027-08-30; closing GRIP =
  $144,000. Cash on 2027-06-30: $397,534.25 + $600,000 - $87,500 - $87,500.04 = $822,534.21.

## December 31 open-year valuation (184 days, s. 125(5)(b))

- On both `2026-12-31` and `2027-12-31`, HoldCo's open year (`07-01` to `12-31`, 184 days) has active business income
  $600,000 x 184/365 = $302,465.75 ($302,466 taxable income) and a prorated business limit of round($500,000 x 184/365)
  = $252,055 (leaving $50,411 general-rate income).
  - Federal: 38% ($114,937) - 10% ($30,247) - 19% SBD on $252,055 ($47,890) - 13% GTR on $50,411 ($6,553) = $30,247.
  - Ontario (2.2% rate): 11.5% ($34,784) - 9.3% SBD on $252,055 ($23,441) = $11,343.
  - Valuation tax = $30,247 + $11,343 = $41,590.
- **2026-12-31 net worth:** $397,534.25 - $87,500 + $302,465.75 + $300,000 investments - $41,590 = $870,910.
- **2027-12-31 net worth:** $822,534.21 + $5,000.04 refund + $302,465.75 + $300,000 investments = $1,430,000 pre-tax,
  less $41,590 valuation tax = $1,388,410.

## Estate wind-up (`2027-07-01` to `2028-01-01`, 185 days, s. 125(5)(b))

- Winding HoldCo up on `2028-01-01` closes a 185-day short year with $302,466 active income (accrued over the 184 days
  through the December 31 death) plus $100,000 taxable capital gain ($200,000 realized on the portfolio) = $402,466
  taxable income, and a business limit prorated over all 185 days of `2027-07-01` to `2028-01-01`: round($500,000 x
  185/365) = $253,425 (leaving $49,041 general-rate active income).
  - Federal: 38% ($152,937) - 10% ($40,247) - 19% SBD on $253,425 ($48,151) + 10 2/3% ART on $100,000 ($10,667) - 13%
    GTR on $49,041 ($6,375) = $68,831.
  - Ontario: 11.5% ($46,284) - 9.3% SBD on $253,425 ($23,569) = $22,715.
  - Less NERDTOH dividend refund (30 2/3% x $100,000 = $30,667) -> net corporate tax = $68,831 + $22,715 - $30,667 =
    $60,879.
- Net share value distributed to the estate (`shares` / `secondaryWill`): $1,430,000 - $60,879 = $1,369,121, settled via
  s. 164(6) `LOSS_CARRY_BACK` (`taxOnShares` = $560,890.83, `afterTaxEstate` = $808,641.67 including $411.50 GST/HST
  credit in Sam's primary will).
