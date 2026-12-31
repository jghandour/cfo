Checked by hand (2026-11-11), before the engine ran: a repayment made as part of a series of loans and repayments
(DUE_FROM_SHAREHOLDER, `partOfASeries`). Alex owes HoldCo $30,000 at the start, lent in 2025, interest-free. On June 30,
2026 he repays it with a bank loan, which he repays from $30,000 he borrows from HoldCo again on July 15, 2026: the
repayment and the re-borrowing are a series (CRA Folio S3-F1-C1 ¶1.84, Example 5), both marked. He repays the $30,000 on
December 31, 2026. The prescribed rate is 3% all of 2026 (Reg. 4301(c); `tax/prescribed-rates.json`). The rest of the
plan is due-from-shareholder's.

- s. 15(2.6) excepts the 2025 advance only if repaid by December 31, 2026 by a repayment "not part of a series of loans
  or other transactions and repayments": the June 30 repayment doesn't count, nor is the July 15 borrowing a new loan
  (Folio Example 7, Years 5 and 6: the debt "for tax purposes" runs on). The December 31 repayment is within the window:
  none of the 2025 advance is income, nothing is deducted (s. 20(1)(j)).
- The interest benefit (s. 80.4(2)) has no series proviso: (d) counts interest on each loan "for the period in the year
  during which it was outstanding", and a loan ends on "its actual cancellation or extinguishment" (Folio S3-F1-C2
  ¶2.37). The June 30 repayment extinguishes the $30,000; the July 15 borrowing is outstanding from its day. Each day's
  closing balance: January 1 to June 29, 180 days, and July 15 to December 30, 169 days: $30,000 × 3% × 349/365 =
  $860.55, other income on December 31.
- 2026: total income $50,000 (the RRSP withdrawal, as in due-from-shareholder) + $860.55 = $50,860.55, the net income
  too (no deduction).
- Corrected 2026-11-12 (the phase 4 review): this file first charged the benefit across the series' gap, as one debt
  January 1 to December 30, 364 days, $897.53, carrying s. 15(2.6)'s series proviso into s. 80.4(2), which has none. The
  engine had matched that wrong figure; with the fix it gives $860.55, and the household's tax, sales tax credits, cash
  and estate move with it (re-recorded).
- The cash moves as paid and lent. HoldCo: $2,000 + $30,000 (June 30) − $30,000 (July 15) + $30,000 (December 31) =
  $32,000 at the end of 2026, nothing owed to it (`repaidByShareholders` $60,000, `lentToShareholders` $30,000). Alex's
  chequing: $50,000 − $30,000 + $30,000 − $30,000 = $20,000. Net worth today: the household's $150,000 less the $30,000
  it owes = $120,000, HoldCo's $2,000 + $30,000.
- 2027: nothing owed, no benefit.
- Worked again 2026-11-13 (the engine's actual ledger for s. 80.4, the reference model's comparison): the June 30 series
  repayment extinguishes the 2025 advance, none of it included (s. 15(2.6) excepts it by the December 31 repayment), and
  the July 15 borrowing is a debt of its own, never included, so s. 80.4(3)(b) doesn't reach it; the December 31
  repayment extinguishes it. The same days owed, January 1 to June 29 and July 15 to December 30: $860.55, unchanged.
