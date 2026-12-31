Checked by hand (2026-11-30), before the engine ran: shares-at-death-policy-on-former-partner with Sam living a year
longer, to the end of 2028, so the claim on the policy Alex's estate took in kind arrives in a year after the wind-up's:
the path where an earlier estate's holdings grow by a claim later (docs/model/estates.md, Conventions: the owner's
decision of 2026-11-30).

- Alex's estate, holding his HoldCo shares for Sam, its heir in the plan, winds HoldCo up on January 1, 2027 as there:
  paid $122,050 (general-rate 26.5% tax of $7,950 on the $30,000 s. 148(1) policy gain, with 72% GRIP of $21,600), the
  whole-life policy on Sam among it in kind at its $30,000 value. Sam's longer life changes none of it.
- `netWorth.estates`: 2026 none (Alex holds HoldCo, `corporations` $100,000); 2027 $124,150 − $25,336.37 = $98,813.63,
  not growing; 2028, Sam's death paying the estate the $200,000 (no premiums), less the policy's $30,000 counted in the
  payout: $98,813.63 + $200,000 − $30,000 = $268,813.63, the end's `familyShares`.
- Sam: her chequing $50,000 with her sales tax credits, $600.50 in 2027 and $634 in 2028 (the engine's, as in
  estates/shares-at-death-no-spouse-policy-payable-to-holdco, a single person's full benefit years): $50,600.50 and
  $51,234.50; her probate $1,234.50 over Ontario's $50,000, to the next $1,000, × 1.5% = $30, `afterTaxEstate`
  $51,204.50. `combined` and `total` 2027 $149,414.13, 2028 $320,048.13; `toHeirs` $51,204.50 + $268,813.63 =
  $320,018.13.

The engine agreed with every figure above.
