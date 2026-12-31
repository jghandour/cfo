Checked by hand (2026-11-30), before the engine ran: shares-at-death-no-spouse with a car lease HoldCo pays for the
whole plan, $6,000 a year each January 15 (`paidBy` HoldCo, a shareholder benefit to Alex, `survivorFactor` 1). Alex
dies at the end of 2026 with no heir to his HoldCo shares, so his estate winds HoldCo up on January 1, 2027, the day
after the year of his death (docs/model/shares-at-death.md); Sam, the plan's other taxpayer, dies at the end of 2027.

- 2026: HoldCo pays the lease, $6,000, Alex's taxable benefit (s. 15(1)), not deductible to HoldCo, which has no income
  and no tax: its cash $100,000 − $6,000 = $94,000 at the year end, what the wind-up pays. Alex's final return: $6,000
  of income, under his basic personal amount ($16,452), so no tax, and his shares' gain is carried away by the estate's
  loss as in shares-at-death-no-spouse (`LOSS_CARRY_BACK`): `sharesFinalReturnTax` nil.
- The estate's tax on its $94,000 non-eligible wind-up dividend (s. 84(2)), grossed up 15% to $108,100 (s. 82(1)(b)),
  with tax/personal/2026's rates and no personal credits: federal 14% × $58,523 + 20.5% × $49,577 = $18,356.51 less 9/13
  of the $14,100 gross-up, $9,761.54 (s. 121(b)): $8,594.97; Ontario 5.05% × $53,891 + 9.15% × $53,894 + 11.16% × $315 =
  $7,687.95, its surtax 20% × ($7,687.95 − $5,818) + 36% × ($7,687.95 − $7,446) = $461.09, less its dividend credit
  15.2283% × $14,100 = $2,147.19: $6,001.85. `sharesEstateTax` $14,596.82; `familyShares` $94,000 − $14,596.82 =
  $79,403.18.
- 2027: HoldCo is gone, so the lease is the household's from the wind-up day (a dissolution is a closing to the expense,
  LifeEvents.findLastDay): Sam's chequing pays the $6,000 on January 15 and no benefit is anyone's. Sam's chequing
  $50,000 − $6,000 + $411.50 of sales tax credits (as in shares-at-death-no-spouse) = $44,411.50, under Ontario's
  $50,000 so no probate: `afterTaxEstate` $44,411.50, `toHeirs` $79,403.18 + $44,411.50 = $123,814.68.
- Before the fix, 2027's lease was HoldCo's still, paid by no one (HoldCo has no 2027 in the run) with a $6,000 benefit
  to Alex, dead a year: Sam's estate kept the $6,000.

The engine agreed with every figure above.
