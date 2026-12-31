# Employer Health Tax at the plan's start: what's owing from last year

Checked by hand when added (2026-11-11), against Ontario's Employer Health Tax Act ss. 1 "taxpayer", 2(1), 2(2), 2.1(2),
3(1) para. 2, 3(2)(a.1), 3(4), (4.01), 5(1) and R.R.O. 1990, Reg. 319 s. 2 (stored in src/test/resources/law), with the
Legislation Act, 2006 s. 88, before the engine ran.

The plan starts January 1, 2026. OpCo, associated with no other employer, holds $2,000,000 and pays Alex $120,000 on the
20th of each month of 2026 ($1,440,000), nothing after. No inflation. Its opening (`payrollTaxBefore`), from its past
returns and its statement of account: subject to the tax in 2023, 2024 and 2025; its 2025 return's total Ontario
remuneration (line 1) $1,440,000, paid as 2026's ($120,000 a month); owing at the start, 2025's December instalment of
$1,758 due January 15, 2026 and the 2025 return's balance (line 7) of $2,134 due March 16, 2026. Its 2024 return's line
1 was $300,000 (not in the request: only last year's is read, for 2026).

- 2025, from which the amounts owing come: its tax, $1,440,000 within the $5,000,000 threshold, the $1,000,000 exemption
  (s. 2.1(2)), 1.95% of the $440,000 over it (s. 2(2)(c)): $8,580. Over $1,200,000, so instalments (s. 3(1) para. 2,
  3(2)(a.1)). 2025 is past the first two consecutive years subject to the tax (2023 and 2024), so R is the rate on
  2024's $300,000 (s. 3(4)(b)): 1.465%. February 15 to September 15 nil (January's to August's $960,000 within the
  exemption, s. 3(4.01)); October 15, on September's, ($120,000 − $40,000) × 1.465% = $1,172; November 15 and December
  15, $1,758 each; January 15, 2026 (a Thursday; Reg. 319 s. 2, the 15th of each of the 11 months after February), on
  December's, $1,758: owing at the start. The return: line 6, $1,172 + 3 × $1,758 = $6,446; line 7, $8,580 − $6,446 =
  $2,134, due March 15, 2026 (s. 5(1)), a Sunday, so March 16 (Legislation Act, 2006 s. 88).
- The start: OpCo's net assets are its cash less what it owes, $2,000,000 − $1,758 − $2,134 = $1,996,108. 2026: it pays
  the $1,758 on January 15 and the $2,134 on March 16, from its cash; neither is a 2026 expense (2025's tax).
- 2026's tax: as 2025's, $8,580 (`payrollTax`).
- 2026's instalments: past the first two years, R is the rate on 2025's $1,440,000, the opening's line 1 (s. 3(4)(b)):
  1.95%. October 15 (a Thursday), ($120,000 − $40,000) × 1.95% = $1,560; November 16 (the 15th a Sunday) and December
  15, $2,340 each, paid in 2026; January 15, 2027's $2,340 owed at 2026's end, paid then.
- The return: line 6, $1,560 + 3 × $2,340 = $8,580; line 7, $8,580 − $8,580 = nil: nothing owing for 2027's March.

Not checked by hand: the payroll deductions and their remittances, Alex's tax and the corporation's income tax.

The engine agreed: 2026's `payrollTax` $8,580, `payrollTaxOwing` nil; 2026's end net assets $3,892 below
employer-health-tax-opening's (the same year, but nothing owing at its start), its income tax the same.
