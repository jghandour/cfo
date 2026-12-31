Checked by hand (2026-11-11), before the engine ran: an advance during the plan (DUE_FROM_SHAREHOLDER,
`advances[].date`). Alex owes HoldCo $10,000 at the start, lent in 2023, interest-free; HoldCo lends him $20,000 more on
April 1, 2026, from its cash ($30,000 at the start) into his chequing account. He repays $10,000 on June 30, 2026 and
$20,000 on March 31, 2027. The prescribed rate is 3% all of 2026 and 2027 (Reg. 4301(c); `tax/prescribed-rates.json`,
its last quarter held after). The rest of the plan is due-from-shareholder's.

- The 2023 advance's window closed December 31, 2024 (ITA s. 15(2.6)), before the start: it was income for 2023 (s.
  15(2)), so it bears no benefit (s. 80.4(3)(b)) and repaying it is deducted (s. 20(1)(j)). The 2026 advance's window
  closes December 31, 2027 (a year after HoldCo's 2026 year end), and it's repaid by then: not income.
- June 30: the repayment goes to the oldest advance first (CRA Folio S3-F1-C1 ¶1.81), the 2023 one, all $10,000 of it:
  deducted, `shareholderLoanDeduction` $10,000.
- The interest benefit (s. 80.4(2)) is the 2026 advance's, from the day lent (owed at that day's end) to the day before
  its repayment: 2026, April 1 to December 31, 275 days: $20,000 × 3% × 275/365 = $452.05; 2027, January 1 to March 30,
  89 days: $20,000 × 3% × 89/365 = $146.30; each other income on December 31.
- 2026: total income $50,000 (the RRSP withdrawal, as in due-from-shareholder) + $452.05 = $50,452.05; net income less
  the $10,000 deduction: $40,452.05.
- HoldCo: $30,000 − $20,000 lent + $10,000 repaid = $20,000 of cash at the end of 2026, $20,000 owed to it
  (`lentToShareholders` $20,000, `repaidByShareholders` $10,000); 2027: + $20,000 repaid = $40,000, nothing owed
  (`repaidByShareholders` $20,000). Net worth today: the household's $150,000 less the $10,000 it owes = $140,000,
  HoldCo's $30,000 + $10,000.
- Alex's chequing in 2026: $50,000 + $20,000 lent − $10,000 repaid = $60,000.

The engine's figures, run after, match every figure above.
