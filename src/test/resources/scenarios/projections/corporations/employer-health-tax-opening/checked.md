# Employer Health Tax at the plan's start: the years subject to it and last year's remuneration

Checked by hand when added (2026-11-11), against Ontario's Employer Health Tax Act ss. 1 "taxpayer", 2(1), 2(2), 2.1(2),
3(1) para. 2, 3(4), (4.01), 5(11) and R.R.O. 1990, Reg. 319 s. 2 (stored in src/test/resources/law), before the engine
ran.

The plan starts January 1, 2026. OpCo, associated with no other employer, holds $2,000,000 and pays Alex $120,000 on the
20th of each month of 2026 ($1,440,000), nothing after. No inflation. Its opening (`payrollTaxBefore`), from its past
returns: subject to the tax in 2024 and 2025; its 2025 return's total Ontario remuneration (line 1) $300,000; nothing
owing at the start.

- 2025, as the opening has it: $300,000 is within the $1,000,000 exemption (s. 2.1(2)), so its tax was nil, and $300,000
  is $1,200,000 or less, so it paid no instalments (s. 3(2)(a.1)): nothing was owing at the start, and OpCo's net assets
  are its cash, $2,000,000. It was subject to the tax all the same, having paid remuneration in Ontario (s. 1
  "taxpayer", 2(1)).
- 2026's tax: $1,440,000 within the $5,000,000 threshold, so the $1,000,000 exemption (s. 2.1(2)); 1.95% of the $440,000
  over it (s. 2(2)(c)): $8,580 (`payrollTax`).
- Instalments (over $1,200,000, s. 3(1) para. 2): 2024 and 2025 are two consecutive years subject to the tax, so 2026 is
  past "the first two consecutive years in which the employer is subject to tax" and R is the s. 2(2) rate on "the total
  Ontario remuneration paid by the employer during the immediately preceding year" (s. 3(4)(b)): the opening's $300,000,
  between $290,000 and $320,000, 1.465%. February 15 to September 15 (January's to August's $960,000) take the exemption
  whole (s. 3(4.01)): nil. October 15 (a Thursday), on September's: ($120,000 − $40,000) × 1.465% = $1,172; November 16
  (the 15th a Sunday; Legislation Act, 2006 s. 88, 89(1)) and December 15: $120,000 × 1.465% = $1,758 each, paid in
  2026; January 15, 2027's $1,758 owed at 2026's end, paid then.
- The return: line 6, every instalment for the year, $1,172 + 3 × $1,758 = $6,446; line 7, $8,580 − $6,446 = $2,134, due
  March 15, 2027 (a Monday; s. 5(11)): `payrollTaxOwing` $2,134, `payrollTaxOwingDue` 2027-03-15.
- Without the opening the plan's convention takes 2024 and 2025 as subject to it all the same, but with no last year's
  remuneration the year's own $1,440,000's 1.95%: $1,560 and $2,340 three times, nothing left for the return.

Not checked by hand: the payroll deductions and their remittances, Alex's tax and the corporation's income tax.

The engine agreed: 2026's `payrollTax` $8,580, `payrollTaxOwing` $2,134 due 2027-03-15 (at 1.95% it would be nil).

Reworked 2026-11-11, from the Act before the engine ran: the scenario had $3,892 owing at the start (a December
instalment and a 2025 balance), which $300,000 of 2025 remuneration can't owe (no instalments, s. 3(2)(a.1), and a nil
tax, s. 2.1(2)). The amounts owing are now employer-health-tax-opening-owing's, whose last year owes them.
