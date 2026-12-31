Checked by hand (2026-11-12), before the engine ran: a repayment set off against a dividend (DUE_FROM_SHAREHOLDER's
`repayments[].setOffAgainst`), modelled on CRA Folio S3-F1-C1 Example 6 (Anne repays her loan by a dividend declared on
her window's last day). Alex owes HoldCo $20,000 lent in 2025. On December 31, 2026, its window's last day (ITA s.
15(2.6): a year after the end of HoldCo's taxation year, December 31, 2025, in which it was lent), HoldCo declares a
$25,000 non-eligible dividend to Alex, paid into his savings account, and $20,000 of it is set off against the debt. The
prescribed rate is 3% throughout (Reg. 4301(c); `tax/prescribed-rates.json`). Alex has no other income; he dies December
31, 2027.

- The set-off repays the debt within its window, and a dividend set off is never part of a series (¶1.86): s. 15(2.6)
  applies, nothing is included under s. 15(2), and nothing is deducted (s. 20(1)(j): no advance was income).
- s. 80.4(2)(d): owed January 1 to December 30, 2026, 364 days: $20,000 × 3% × 364/365 = $598.36, no interest paid, so a
  benefit of $598.36 on December 31, 2026. 2027: nothing owed, no benefit.
- The dividend is declared and taxed in full: taxable amount $25,000 × 115% = $28,750 (s. 82(1)(b)(i), the 15%
  gross-up), with its dividend tax credits, as for any $25,000 non-eligible dividend (the set-off changes no line of the
  return). 2026's total income: $28,750 + $598.36 = $29,348.36, net income the same.
- Only the net reaches Alex: his savings account gets $25,000 and pays the $20,000 set off the same day, $5,000 at the
  end of 2026; his chequing account pays nothing for it, $1,000 at the end of 2026.
- HoldCo keeps the set-off as the debt repaid: `repaidByShareholders` $20,000 in 2026; its cash $10,000 + $20,000 −
  $25,000 = $5,000 at the end of 2026. It has no income in 2026, so no tax, and no refundable dividend tax on hand to
  refund.

The engine's figures, run after, match every figure above (its tax: $300, the Ontario Health Premium; the dividend tax
credits leave no federal or Ontario tax).
