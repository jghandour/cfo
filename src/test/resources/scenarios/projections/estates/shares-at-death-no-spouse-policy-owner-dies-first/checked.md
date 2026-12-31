Checked by hand (2026-12-01), after the engine ran (a probe of this request was run first):
shares-at-death-no-spouse-policy-payable-to-holdco with Alex, not Sam, owning the term policy on Sam's life payable to
HoldCo ($50,000, a $1,000 yearly premium). Alex dies at the end of 2026 with no heir to his HoldCo shares, so his estate
winds HoldCo up on January 1, 2027 and holds what it pays for Sam, its heir in the plan; Sam dies at the end of 2028.

- 2026: Alex pays the premium from the chequing, $50,000 − $1,000 = $49,000; HoldCo `corporations` $100,000.
- The wind-up pays Alex's estate $83,547.55 after its tax at his death (as in shares-at-death-no-spouse).
- From his death the policy is his estate's: it pays the 2027 and 2028 premiums, so `estates` is $83,547.55 − $1,000 =
  $82,547.55 in 2027.
- Sam's death pays the claim with HoldCo gone and no other beneficiary: the Insurance Act pays it to the insured, the
  one who made the contract (Alex, s. 171(1) "insured"), or their personal representative (s. 194(1)(c)); Alex died
  first, so his estate, $50,000 (BENEFICIARY_WOUND_UP names it). `estates` 2028: $82,547.55 − $1,000 + $50,000 =
  $131,547.55, the end's `familyShares`.
- Sam: her chequing $49,000 with her sales tax credits, $600.50 in 2027 and $634 in 2028 (the engine's, as there):
  $49,600.50 and $50,234.50, no premiums now. Probate on $234.50 over $50,000, to the next $1,000, × 1.5% = $15:
  `afterTaxEstate` $50,219.50; `toHeirs` $50,219.50 + $131,547.55 = $181,767.05.
- `combined` and `total`: 2027 $49,600.50 + $82,547.55 = $132,148.05; 2028 $50,234.50 + $131,547.55 = $181,782.05.

The engine agreed with every figure above.
