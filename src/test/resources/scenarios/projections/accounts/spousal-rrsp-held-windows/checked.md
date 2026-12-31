# A spousal RRSP held only in the years a premium reaches

Checked by hand 2026-11-11, worked from the law before the engine ran; the engine agreed when run.

Sam's spousal RRSP (Alex the contributor) is held while a withdrawal would be attributed to Alex (attribution avoided).
s. 146(8.3)(a) attributes a withdrawal only to the extent of Alex's premiums in its year and the two before, so each
premium year holds the plan for its own three calendar years, not the plan's whole span to its latest premium. Alex paid
$1,000 in 2024 (prior contributions) and pays $500 on 2028-01-15:
- 2026: 2024 is among 2024-2026, so held. The $900 named on the spousal RRSP comes from chequing: $100,000 − $900 =
  $99,100. `lockedPeriods` 2026-01-01 to 2027-01-01.
- 2027: no premium in 2025-2027, so not held (before this fix, held from the start to the latest premium's window's
  end). The $900 is withdrawn from it at 10% withholding on a lump sum up to $5,000 (federal 7%, Reg. 103(4), and
  Ontario's 3%): $1,000 gross, $100 withheld, Sam's income, not Alex's. Spousal RRSP $9,000.
- 2028: the 2028 premium is among 2026-2028, so held again; the window would run through 2030, but s. 146(8.7)(a)
  doesn't attribute anything in the year Alex dies (2029), so the hold ends 2029-01-01 (`lockedPeriods` 2028-01-01 to
  2029-01-01; none in 2027). The premium goes in ($9,500) and the $900 comes from chequing. Sam dies in 2028: the $9,500
  is paid to Alex.

The returns: Sam's $1,000 in 2027 and the $9,500 at death are under the credits, so no tax; the $100 withheld is
refunded in 2028. The sales tax credits ($823 in 2027, $1,646 in 2028, $823 in 2029) aren't worked here
(SalesTaxCreditModelComparisonTest checks them against the law). Cash: 2027 $99,100 + $823 = $99,923; 2028 $99,923 −
$500 − $900 + $1,646 + $100 + $9,500 = $109,769.
