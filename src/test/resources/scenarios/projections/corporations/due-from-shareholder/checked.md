Checked by hand (2026-10-27), what a person owes their corporation (DUE_FROM_SHAREHOLDER): Alex owes HoldCo $30,000 at
the start, $10,000 lent in 2023 and $20,000 in 2025, interest-free, and repays $25,000 on June 30, 2026 and $5,000 on
December 31, 2026; the prescribed rate is 3% all of 2026 (Reg. 4301(c); `tax/prescribed-rates.json`).

- The 2023 advance's window closed December 31, 2024 (a year after HoldCo's 2023 year end, ITA s. 15(2.6)), before the
  start: it was income for 2023 (s. 15(2)), so it carries no interest benefit (s. 80.4(3)(b)) and repaying it is
  deducted (s. 20(1)(j)). The 2025 advance's window closes December 31, 2026, and it's repaid by then.
- June 30: the repayment goes to the oldest advance first (CRA Folio S3-F1-C1 ¶1.81): $10,000 of the 2023 advance
  (deducted, `shareholderLoanDeduction` $10,000) and $15,000 of the 2025 one, leaving $5,000; December 31 repays that.
- The interest benefit (s. 80.4(2)), on the 2025 advance only, owed until the day before each repayment: $20,000 × 3% ×
  180/365 (January 1 to June 29) + $5,000 × 3% × 184/365 (June 30 to December 30) = $295.89 + $75.62 = $371.51, other
  income on December 31.
- 2026: total income $50,000 (the RRSP withdrawal that pays $35,000, 30% withheld, Reg. 103(4) and
  `registered/rrsp.json`) + $371.51 = $50,371.51; net income less the $10,000 deduction: $40,371.51.
- HoldCo: $2,000 + $30,000 repaid = $32,000 of cash, nothing owed to it at the end of 2026 (`repaidByShareholders`
  $30,000). Net worth today: the household's $150,000 less the $30,000 it owes = $120,000, HoldCo's $2,000 + $30,000.
- 2027: nothing owed, no benefit; Alex dies December 31, 2027.
