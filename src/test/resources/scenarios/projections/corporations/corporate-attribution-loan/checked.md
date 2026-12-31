Checked by hand (2026-11-12), worked from the law before the engine ran: the corporate attribution rule on a loan to a
corporation (ITA s. 74.4(2), the outstanding amount s. 74.4(3)(b), read in src/test/resources/law/).

HoldCo (not a small business corporation) owes Alex $100,000 on his shareholder loan account at the start (lent before
the plan), one of its main purposes taken to be to benefit Sam (`mainPurposeToBenefitDesignatedPerson`). Sam, his spouse
(a designated person, s. 74.5(5)), holds all 10 of HoldCo's preferred shares, so 10% or more of a class: a specified
shareholder (s. 248(1), read as s. 74.4(2)(a) reads it). The loan is SCHEDULED, 6 months after the year end: the opening
balance's year end is December 31, 2025, so HoldCo ($200,000 of cash) repays the $100,000 on June 30, 2026. The loan
bears no interest ((e) nil), Alex received no shares for it ((f) nil) and Sam has no dividends ((g) nil). The prescribed
rate is 3% all of 2026 (`tax/prescribed-rates.json`).

- 2026, (d): the outstanding amount is the principal, $100,000, less each repayment from when it's received (s.
  74.4(3)(b)); the repayment day counts at what was owed at its start (the convention a transfer's day has the other
  way: from the day after it). January 1 to June 30, 181 days: $100,000 x 3% x 181/365 = $1,487.67; July 1 to December
  31 nothing is owed. Deemed interest $1,487.67 (line 12100).
- Alex's 2026 return: $1,487.67 of income, under the basic personal amount: no tax.
- 2027: nothing owed, nothing deemed.
