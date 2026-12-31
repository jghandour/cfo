# Employer Health Tax after a fall in payroll: instalments at last year's rate

Checked by hand when added (2026-11-15), against Ontario's Employer Health Tax Act ss. 2(2), 2.1(2), 3(1) para. 2, 3(4),
(4.01), 5(11), 6(1) and R.R.O. 1990, Reg. 319 s. 2 (stored in src/test/resources/law), before the engine ran.

The plan starts January 1, 2026. OpCo, associated with no other employer, holds $2,000,000 and pays Alex $120,000 on the
20th of each month of 2026 ($1,440,000), nothing after. No inflation. Its opening (`payrollTaxBefore`): subject to the
tax in 2024 and 2025, its 2025 return's total Ontario remuneration $3,000,000: the payroll fell by more than half.

- 2026's tax: $1,440,000 within the $5,000,000 threshold, so the $1,000,000 exemption (s. 2.1(2)); 1.95% of the $440,000
  over it (s. 2(2)(c)): $8,580 (`payrollTax`).
- Instalments (over $1,200,000, s. 3(1) para. 2), past the first two consecutive years subject to the tax, so R is the
  s. 2(2) rate on last year's $3,000,000 (s. 3(4)(b)): 1.95%. January's to August's $960,000 take the exemption whole
  (s. 3(4.01)): nil. October 15, on September's: ($120,000 − $40,000) × 1.95% = $1,560; November 16 (the 15th a Sunday),
  December 15 and January 15, 2027: $120,000 × 1.95% = $2,340 each. In all $8,580.
- The return: line 7, $8,580 − $8,580 = nil: `payrollTaxOwing` nil, no refund. Last year's higher payroll overpays
  nothing: instalments are due only above $1,200,000 (s. 3(1) para. 2), where the year's own rate is already s. 2(2)'s
  highest, so last year's (or an estimate's, s. 3(4)(a)) is never above it; and the instalments take the year's
  exemption, so they add up to the year's tax at most. A balance the return shows overpaid (line 7 negative) is refunded
  with the return, on its day (s. 6(1)(a)); under Ontario's rates none arises from s. 3(4).

Not checked by hand: the payroll deductions and their remittances, Alex's tax and the corporation's income tax.
