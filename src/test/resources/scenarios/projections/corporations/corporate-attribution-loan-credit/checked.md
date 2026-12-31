Checked by hand (2026-11-12), worked from the law before the engine ran: a loan to a corporation made during the year,
by a shareholder paying its expenses (ITA s. 74.4(2), the outstanding amount s. 74.4(3)(b)(i), read in
src/test/resources/law/).

HoldCo (not a small business corporation) owes Alex nothing on his shareholder loan account at the start, one of its
main purposes taken to be to benefit Sam (`mainPurposeToBenefitDesignatedPerson`). Sam, his spouse (a designated person,
s. 74.5(5)), holds all 10 of HoldCo's preferred shares: a specified shareholder (s. 248(1)). On March 1, 2026 Alex pays
$12,000 of HoldCo's costs from his chequing, REIMBURSED: credited to his loan, so HoldCo owes him $12,000 from that day,
a loan of money made on March 1. The loan is SCHEDULED, 6 months after the year end. No interest ((e) nil), no shares
received ((f) nil), no dividends to Sam ((g) nil). The prescribed rate is 3% in 2026 and after (the last listed
quarter's, `tax/prescribed-rates.json`).

- 2026, (d): the outstanding amount is the principal "at the time the loan was made" (s. 74.4(3)(b)(i)), $12,000 from
  March 1; it counts from the day after it's made, as a transfer from the day after it (the Convention a repayment has
  too): March 2 to December 31, 305 days, $12,000 x 3% x 305/365 = $300.82 (line 12100). Before the fix the engine read
  only the January 1 balance (nil) and gave nothing.
- 2027, (d): $12,000 owed on January 1 (credited to the account at the 2026 year end), repaid June 30, 2027 (six months
  after the year end the credit was posted at); January 1 to June 30, 181 days: $12,000 x 3% x 181/365 = $178.52.
- Alex's returns: $300.82 and $178.52 of income, under the basic personal amount: no tax.
