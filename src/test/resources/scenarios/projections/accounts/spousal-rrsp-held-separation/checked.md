# A spousal RRSP held until the spouses live apart

Checked by hand 2026-11-11, worked from the law before the engine ran; the engine agreed when run.

Sam's spousal RRSP ($10,000; Alex paid $1,000 into it in 2025) is held while a withdrawal would be attributed to Alex
(attribution avoided). Their union ends on 2027-05-01. s. 146(8.3) attributes a withdrawal only when Alex "is not living
separate and apart ... at that time by reason of the breakdown", up to Alex's premiums of its year and the two before
(2025 reaches 2025-2027). So the hold runs from 2026-01-01 to 2027-05-01, the earlier of the window's end (2028-01-01)
and the separation: `lockedPeriods` (each held time reaching into the year, from its start) 2026-01-01 to 2027-05-01 in
2026, 2027-01-01 to 2027-05-01 in 2027.
- 2026-03-02: held, so the $900 named on it comes from chequing: $100,000 − $900 = $99,100.
- 2027-03-01: still together, held: chequing pays again.
- 2027-09-01: apart, not held (before this fix, held to 2028-01-01). $1,000 withdrawn at 10% (federal 7%, Reg. 103(4),
  and Ontario's 3%), $100 withheld, Sam's income: the plan $9,000. Cash $99,100 − $900 + $1,201 of sales tax credits
  (not worked here) = $99,401.
- 2028: the $100 is refunded (Sam's $1,000 is under the credits); Sam dies and the $9,000 left is paid to Alex. Cash
  $99,401 + $1,268 of credits + $100 + $9,000 = $109,769.
