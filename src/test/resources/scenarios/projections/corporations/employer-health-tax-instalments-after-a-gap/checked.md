# Employer Health Tax instalments after a year without payroll

Checked by hand when added (2026-11-10), against Ontario's Employer Health Tax Act ss. 1 "taxpayer", 2(1), 2(2), 2.1(2),
3(1) para. 2, 3(4), (4.01), 5(11) and R.R.O. 1990, Reg. 319 s. 2 (stored in src/test/resources/law), before the engine
ran.

The plan starts January 1, 2026. OpCo, associated with no other employer, pays Alex $100,000 on the 20th of each month
of 2026 ($1,200,000), nothing in 2027, and $120,000 on the 20th of each month of 2028 ($1,440,000). No inflation.

- 2026, the plan's first year: OpCo pays remuneration, so it's subject to the tax (s. 2(1) "every employer"; s. 1
  "taxpayer", "whether or not that person is liable"), and the plan has no year before it: taken as past its first two
  years. $1,200,000 isn't over s. 3(1)'s $1,200,000, so no instalments: the tax, 1.95% × ($1,200,000 − $1,000,000) =
  $3,900, is paid with the return on March 15, 2027.
- 2027: no remuneration, no tax.
- 2028: past "the first two consecutive years in which the employer is subject to tax" (s. 3(4) R (b)), which 2027's gap
  doesn't start again, so R is the s. 2(2) rate on "the total Ontario remuneration paid by the employer during the
  immediately preceding year": 2027's nil, $200,000 or less, 0.98% (s. 2(2)(a)). The year's tax is 1.95% × ($1,440,000 −
  $1,000,000) = $8,580.
- Over $1,200,000, so instalments on February 15, 2028 and the 15th of each of the next 11 months (Reg. 319 s. 2), each
  (S − E) × R: January's to August's $960,000 take the exemption whole (s. 3(4.01)), so none to pay; October 16, 2028
  (the 15th a Sunday; Legislation Act, 2006 s. 88, 89(1)), on September's: ($120,000 − $40,000) × 0.98% = $784; November
  15, December 15 and January 15, 2029: $120,000 × 0.98% = $1,176 each. $4,312 in all; the return's balance, $8,580 −
  $4,312 = $4,268, is paid on March 15, 2029 (s. 5(11)).

Before this check the engine took 2028 for a first year (no remuneration in 2027), its own $1,440,000's 1.95%: $1,560
and $2,340 three times.

Not checked by hand: the payroll deductions and their remittances, Alex's tax and the corporation's income tax.
