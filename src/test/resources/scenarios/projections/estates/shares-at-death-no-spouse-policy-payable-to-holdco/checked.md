Checked by hand (2026-11-30), before the engine ran: shares-at-death-no-spouse with a term policy Sam owns on her own
life, payable to HoldCo: $50,000, a $1,000 yearly premium, issued 2016 for 20 years; Sam lives a year longer, to the end
of 2028. Alex dies at the end of 2026 with no heir to his HoldCo shares, so his estate winds HoldCo up on January 1,
2027, the day after the year of his death (docs/model/shares-at-death.md).

- Sam pays the premiums, 2026 to 2028, from her chequing: $50,000 − $3,000 + her sales tax credits, $600.50 in 2027 and
  $634 in 2028 (the engine's, not worked again here: a single person's full benefit years) = $48,234.50 at her death,
  under Ontario's $50,000 so no probate, her `afterTaxEstate`.
- Sam's death pays the $50,000 to HoldCo's place: HoldCo is gone, so the claim is its estate's, Alex's (a convention,
  docs/model/shares-at-death.md), which holds HoldCo's shares for Sam, its heir in the plan, so it counts in
  `familyShares` with the wind-up's: $83,547.55 (as in shares-at-death-no-spouse) + $50,000 = $133,547.55. `toHeirs`
  $133,547.55 + $48,234.50 = $181,782.05.
- The yearly net worth's `estates` (docs/model/estates.md, Conventions: the owner's decision of 2026-11-30): nothing in
  2026, while Alex holds HoldCo (`corporations` $100,000); from the wind-up, the estate's proceeds after their tax at
  his death, $83,547.55 in 2027, not growing, and $133,547.55 in 2028 with the claim: the end's `familyShares`.
  `combined` and `total` 2027 $48,600.50 + $83,547.55 = $132,148.05, 2028 $48,234.50 + $133,547.55 = $181,782.05.
- Before the fix the claim reached the estate and stopped there, counted nowhere.

The engine agreed with every figure above. (Made with Sam dying at the end of 2027 in the commit that counted the claim;
given its third year here, before the engine ran again, to show the claim arriving after the wind-up.)
