Checked by hand (2026-11-16), from the law before the engine ran: a debt called at death inside an open s. 15(2.6)
window is repaid within it, so it's answered, not refused as an advance lent before the start and owed at its close.
Alex owes HoldCo $10,000 lent in 2025, owed at the start (2026-01-01), with no repayments, and dies December 31, 2026
(born 1966-01-01, life expectancy 60).

- The window: s. 15(2.6) excepts "a loan ... repaid within one year after the end of the taxation year of the lender ...
  in which the loan was made". HoldCo's years end December 31, so the 2025 loan's window closes 2026-12-31, after the
  start: no year before the plan is reached unless the loan is still owed then.
- The call: what Alex owes at the death is repaid that day from Alex's chequing account
  (docs/model/shareholder-debts.md, How it works). That's a repayment in cash on 2026-12-31, the window's last day,
  which "within one year after" takes in (Folio S3-F1-C1 Example 6: Anne's dividend on the window's last day repays
  within it), funded by no new borrowing, so not part of a series. So s. 15(2) doesn't apply: nothing is included for
  2025 (`included` $0), and nothing is refused.
- The deduction: s. 20(1)(j) deducts only the part of a repayment that "was by virtue of subsection 15(2) included in
  computing the taxpayer's income for a preceding taxation year": none was, so the $10,000 repaid deducts $0.
- The interest benefit (s. 80.4(2), Alex's by shareholding; s. 80.4(1) needs a loan received because of an office or
  employment, which isn't the fact): nothing is included, so s. 80.4(3)(b) leaves none of it out. The debt is
  outstanding (s. 80.4(2)(d)) from January 1 to December 30, its closing balance nil on the 31st, the day it's repaid:
  364 days at the prescribed rate, 3% in each quarter of 2026 (Reg. 4301(c), `reference/tax/prescribed-rates.json`),
  over 2026's 365 days: $10,000 x 3% x 364/365 = $299.18. No interest is paid (s. 80.4(2)(e)), so the benefit is $299.18
  for 2026, dated December 31 (the call date), income by s. 15(1) through s. 15(9), on the final return.
- Cash: Alex's chequing $50,000 less the $10,000 repaid = $40,000 at the end of 2026; HoldCo's cash $2,000 + $10,000 =
  $12,000, with nothing owed to it (`dueFromShareholders` $0) and nothing owed by the household (`owedToCorporations`
  $0).
- Tax: the final return's only income is the $299.18 benefit, under the basic personal amount, so no tax.
- Net worth today: the household's $50,000 less the $10,000 it owes = $40,000; HoldCo's $2,000 + $10,000 = $12,000. At
  the end of 2026 the same, the debt repaid: $40,000 and $12,000.

The engine agreed on every figure above when it ran (`otherIncome` 299.18, no tax, chequing 40,000, HoldCo's cash 12,000
with 10,000 `repaidByShareholders`). The estate's figures (the HoldCo shares at death, the tax on them and the estate
after it) are the shares at death model's, the same as in due-from-shareholder-at-death, whose shares are worth the same
$12,000; they aren't checked here.
