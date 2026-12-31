Checked by hand (2026-11-30), before the engine ran: shares-at-death-no-spouse with HoldCo lending Sam, who outlives
Alex, $20,000 on March 2, 2026 (DUE_FROM_SHAREHOLDER, Sam the borrower), nothing repaid in the plan. Alex dies at the
end of 2026 with no heir to his HoldCo shares, so his estate winds HoldCo up on January 1, 2027, the day after the year
of his death (docs/model/shares-at-death.md).

- HoldCo's last day is December 31, 2026 (LifeEvents.findLastDay): the debt is called then, as at a closing
  (docs/model/shareholder-debts.md), and Sam repays the $20,000 from her chequing into HoldCo that day. Repaid within a
  year of HoldCo's 2026 year end, it isn't Sam's income (s. 15(2.6)).
- Sam's interest benefit (s. 80.4(2), 3% in 2026, `tax/prescribed-rates.json`), from the day lent to the day before the
  repayment, March 2 to December 30, 304 days: $20,000 × 3% × 304/365 = $499.73, her other income for 2026, under her
  basic personal amount: no tax, and her 2027 sales tax credits are shares-at-death-no-spouse's ($411.50).
- HoldCo's cash at the end of 2026: $100,000 − $20,000 + $20,000 = $100,000, nothing owed to it, so the wind-up, the
  estate's tax and `familyShares` ($83,547.55) are shares-at-death-no-spouse's; Sam's chequing ends 2026 at $50,000 and
  2027 at $50,411.50, her `afterTaxEstate` $50,396.50 after $15 of probate, `toHeirs` $133,944.05.
- Before the fix the debt ran on past the wind-up to Sam's death at the end of 2027 and she repaid it then to a HoldCo
  the run no longer had: the $20,000 left the household for nothing (her 2026 chequing $70,000), while the wind-up had
  already counted the receivable in what it paid Alex's estate.

The engine agreed with every figure above.
