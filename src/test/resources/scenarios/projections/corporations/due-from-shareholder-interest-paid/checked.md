Checked by hand (2026-11-12), before the engine ran: interest a shareholder pays on what they owe their corporation
(DUE_FROM_SHAREHOLDER's `interestPaid`). Alex owes HoldCo $20,000 lent in 2025, repaid December 31, 2026, its window's
last day (ITA s. 15(2.6)): not income. He pays HoldCo interest for 2026 of $200 on June 30, 2026 and $100 on January 30,
2027, from his chequing account. The prescribed rate is 3% throughout (Reg. 4301(c); `tax/prescribed-rates.json`). The
rest of the plan is due-from-shareholder's: the RRSP withdrawal pays the $35,000 of living, Alex dies December 31, 2027.

- The interest at the prescribed rate (s. 80.4(2)(d)), owed January 1 to December 30, 2026, 364 days: $20,000 × 3% ×
  364/365 = $598.36.
- (e)(i): "interest for the year paid ... not later than 30 days after the end of the year": the $200 and the $100 of
  January 30, 2027 (the 30th day after December 31) both count. The benefit is the excess: $598.36 − $300 = $298.36,
  other income on December 31, 2026. Nothing is deducted: the interest is on money lent into his chequing account, not
  borrowed to earn income (s. 20(1)(c)(i)), and the repayment is of an advance that wasn't income (s. 20(1)(j)).
- 2026: total income $50,000 (the RRSP withdrawal) + $298.36 = $50,298.36, net income the same. 2027: nothing owed, no
  benefit.
- Alex's chequing (the living paid from the RRSP): $50,000 − $20,000 repaid − $200 = $29,800 at the end of 2026; the
  $100 leaves it on January 30, 2027.
- HoldCo: its interest income is $300 in 2026 and none in 2027 (s. 12(1)(c); `interestFromShareholders`): s. 12(3)
  includes a corporation's interest "that accrues to it to the end of the year, or becomes receivable or is received by
  it before the end of the year", and the $100 paid January 30, 2027 is for 2026, so it accrued to HoldCo by December
  31, 2026, owed to it then (`dueFromShareholders` $100 at the end of 2026). Income from property, so aggregate
  investment income (s. 125(7)) and investment income for its refundable tax (s. 129(4)), as interest on its cash is.
  Cash: $2,000 + $200 + $20,000 = $22,200 at the end of 2026, its tax owing, net assets $22,200 + $100 − $150.50 =
  $22,149.50; 2027: + $100 − 2026's $150.50 = $22,149.50, nothing owed to it.
- HoldCo's 2026 tax on the $300 (a CCPC's investment income, no small business deduction): federal 38% − 10% (s. 124)
  + 10 2/3% (s. 123.3) = 38 2/3%, $116.00; Ontario 11.5%, $34.50; $150.50 in all. Its non-eligible refundable dividend
    tax on hand gains 30 2/3% of its aggregate investment income (s. 129(4) "non-eligible refundable dividend tax on
    hand" (a)(i)): $92.00. 2027: no income, no tax.

The engine's figures, run after, match every figure above.

Corrected 2026-11-12 (the phase 4 review): this file first booked the $100 as HoldCo's 2027 income, by the day it was
received (2026: income $200, tax $100.33, NERDTOH + $61.33; 2027: $100, $50.17, + $30.67), missing s. 12(3)'s accrual.
The engine had matched that wrong reading; reworked from s. 12(3) before the fixed engine ran, it matches the figures
above. Alex's income and tax don't move; at the end of 2026 the household owes HoldCo the $100 (`owedToCorporations`),
its net worth $100 less, and the estate moves with HoldCo's tax.
