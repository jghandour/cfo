# A spousal RRSP held only from the spouses' union

Checked by hand 2026-11-11, worked from the law before the engine ran; the engine agreed when run.

Alex and Sam become spouses on 2026-07-01. Alex pays $500 into Sam's spousal RRSP ($10,000) on 2026-08-03, and the plan
is held while a withdrawal would be attributed to Alex (attribution avoided). s. 146(8.3) attributes to "the taxpayer"
an amount included in the income of "the taxpayer's spouse"; before 2026-07-01 Sam isn't Alex's spouse, so nothing paid
then is attributed, whatever premium the year holds. The 2026 premium reaches 2026-2028 (s. 146(8.3)(a)), and Alex dies
in 2029 (s. 146(8.7)(a)), so the plan is held from 2026-07-01 to 2029-01-01: `lockedPeriods` 2026-07-01 to 2029-01-01 in
2026, from January 1 to 2029-01-01 in 2027 and 2028, none in 2029.
- 2026-03-02: before the union, not held (before this fix, held from January 1): $1,000 withdrawn at 10% (federal 7%,
  Reg. 103(4), and Ontario's 3%), $100 withheld, Sam's income. The plan $9,000, then $9,500 with the premium.
- 2026-09-01: held, so the $900 named on it comes from chequing: $100,000 − $500 − $900 = $98,600.
- 2027-03-01: held: chequing pays again; the $100 withheld is refunded (Sam's $1,000 is under the credits). Cash $98,600
  − $900 + $100 + $823 of sales tax credits (not worked here) = $98,623.
- 2028: Sam dies; the $9,500 is paid to Alex. Cash $98,623 + $1,646 of credits + $9,500 = $109,769.
