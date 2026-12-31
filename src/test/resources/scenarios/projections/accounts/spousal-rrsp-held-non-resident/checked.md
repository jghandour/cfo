# A spousal RRSP drawn while the contributor is a non-resident

Checked by hand 2026-11-11, worked from the law before the engine ran; the engine agreed when run.

Sam's spousal RRSP ($10,000; Alex paid $1,000 into it in 2025) is held while a withdrawal would be attributed to Alex
(attribution avoided). Alex ceases to reside in Canada from 2027-02-01 to 2027-04-01 (Alex's OAS starts at 70, after the
plan, so it pays nothing here). s. 146(8.7)(b): s. 146(8.3) doesn't apply where the taxpayer or the spouse "is a
non-resident at the particular time". The 2025 premium reaches 2025-2027, so the plan is held 2026-01-01 to 2027-02-01
and 2027-04-01 to 2028-01-01, not while Alex is abroad. `lockedPeriods`, the held times reaching into the year from its
start: 2026-01-01 to 2027-02-01 in 2026; 2027-01-01 to 2027-02-01 and 2027-04-01 to 2028-01-01 in 2027.
- 2026-03-02: held, so the $900 named on it comes from chequing: $100,000 − $900 = $99,100.
- 2027-03-01: Alex abroad, not held (before this fix, held to 2028-01-01): $1,000 withdrawn at 10% (federal 7%, Reg.
  103(4), and Ontario's 3%; a resident's withholding, as Sam is one), $100 withheld, Sam's income. The plan $9,000.
- 2027-06-01: Alex back, held: chequing pays. Cash $99,100 − $900 + $823 of sales tax credits (not worked here) =
  $99,023.
- 2028: the $100 is refunded (Sam's $1,000 is under the credits); Sam dies and the $9,000 left is paid to Alex. Cash
  $99,023 + $1,646 of credits + $100 + $9,000 = $109,769.
