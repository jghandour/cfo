Checked by hand (2026-11-07), worked from the law before the engine ran: a January rework that makes last year claim the
small business deduction moves this year's balance-due day (ITA s. 248(1) "balance-due day" (d)(i): a CCPC's is three
months after the year end where it claimed a deduction under s. 125 for the year or the preceding year and its taxable
income for the preceding year doesn't exceed its business limit for that year; else two, (d)(ii)), read in
src/test/resources/law/.

OpCo (Alex's, alone) opens 2026 with a $10,000 non-capital loss carried forward, $50,000 of cash, a fund worth $40,000
at a cost of $20,000 and $30,000 of XEQT at a cost of $50,000; $10,000 of business income in 2026 only; no returns.

- 2026 as filed: February 1 sells half the fund, a $10,000 gain; December 20 sells $15,000 of XEQT at a cost of $25,000,
  a $10,000 loss: no net gain. Its $10,000 of business income less the $10,000 loss carried forward (s. 111(1)(a))
  leaves no taxable income, so no small business deduction (s. 125(1): the least of its business income, its taxable
  income and its limit).
- January 10, 2027: OpCo buys $15,000 of XEQT, 21 days after the sale, as many units as it sold: the whole loss is
  deemed nil (s. 40(3.3), (3.4)(a)) and 2026 is reworked: a $10,000 net gain, $5,000 taxable, so taxable income $15,000
  − $10,000 = $5,000, and a small business deduction on the least of $10,000, $5,000 and $500,000: $5,000.
- 2027: February 1 sells the rest of the fund, a $10,000 gain, $5,000 taxable; no business income, so no deduction. The
  year's balance is due three months after its end, March 31, 2028: 2026, as reassessed, claimed the deduction and its
  $5,000 of taxable income is under its $500,000 limit. As filed, 2026 claimed none, so it would be two, February 29,
  2028: the date the rework left it at before (it kept the filed year's deduction).

Not checked by hand: the tax amounts, and 2028 (Alex's death).

Once the engine ran: 2026 as reworked has $5,000 of taxable income and $5,000 of small business income; 2027's balance
is due 2028-03-31. Run with the rework keeping the filed year's deduction, it was 2028-02-29.
