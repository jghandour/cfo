Checked by hand 2026-11-23, worked from the law before the engine ran (D6: a corporation with only preferred shares, one
class holding the right to the remaining property).

Alex, single, holds HoldCo's 100 class A preferred shares (redeemable for $100,000, paid-up capital $100, cost $100);
Kid holds its 100 class B preferred (redeemable for $50,000, paid-up capital $100, cost $100), the class the articles
give the right to the remaining property on dissolution (`remainingProperty`, OBCA s. 22(3)(b)). HoldCo has $300,000 of
cash earning nothing, no income, no pools. Alex dies at the end of 2026, with no other income.

- His shares' value is HoldCo's wind-up (s. 70(5): fair market value immediately before the death): no tax, no refund,
  $300,000 paid out. Each class's redemption value first, $100,000 to class A and $50,000 to class B; the remaining
  $150,000 is the remaining property, class B's alone (OBCA s. 22(4)(b)): class A $100,000, class B $200,000. Alex's
  shares are worth $100,000 (`shares`), a $99,900 gain over their $100 cost (`sharesGain`); Kid's $200,000 are outside
  the estate.
- The calculator's ways all wind HoldCo up (no pipeline: docs/model/shares-at-death.md, Scope). Through the estate's
  wind-up in its first taxation year (to December 30, 2027): class A's $100,000 is its $100 of paid-up capital and a
  $99,900 non-eligible dividend (s. 84(2); no CDA, no GRIP); the estate's loss on the shares, proceeds $100 (s. 54
  "proceeds of disposition" (j)) against their $100,000 cost, $99,900, nothing off it (s. 112(3.2)(a): no capital
  dividend), carried back to the final return (s. 164(6)), which then has no tax (`sharesFinalReturnTax` nil). The
  estate's T3: the dividend grossed up 15%, $14,985, taxable income $114,885, no personal credits. Federal 14% ×
  $58,523 + 20.5% × $56,362 = $19,747.43, less the dividend tax credit 9/13 × $14,985 = $10,374.23: $9,373.20 (a
  graduated rate estate pays no minimum tax, docs/model/estate-tax.md). Ontario 5.05% × $53,891 + 9.15% × $53,894 +
  11.16% × $7,100 = $8,445.16; the surtax on that gross tax amount (Taxation Act, 2007 s. 16(2): the dividend tax
  credit, s. 19.1, comes after it), 20% × ($8,445.16 − $5,818) + 36% × ($8,445.16 − $7,446) = $885.13; less the dividend
  tax credit, 0.152283 × $14,985 = $2,281.96 (2027's rate): $7,048.33. In all $16,421.53 (`taxOnShares`). The 50%
  solution comes to the same (no capital dividend to keep the loss from), so the tie is the loss carry-back's
  (`sharesWay`); double tax adds the final return's tax on the gain, dearer.
- Worked after the engine ran: the last bullet, first worked as though the gain could stay on the final return untaxed
  in the estate, which none of the calculator's ways does, and with Ontario's surtax after the dividend tax credit; both
  corrected from the law above.
