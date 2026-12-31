Checked by hand when made (2026-11-30, from shares-at-death-policy-not-yet-issued, whose policy, issued after Alex's
death, would have been issued to a corporation his estate had already wound up), the value worked from the law before
the engine ran (s. 70(5)(a), (5.3), 251(1)(a), (2)(a)).

shares-at-death-no-spouse with a ten-year term policy HoldCo held on Sam from January 1, 2016, its coverage ended
December 31, 2025, a fair market value of $45,000 given; Alex and Sam lived common-law from January 1, 2017 to March 1,
2026, so Sam was neither related to Alex at the policy's issue nor at his death (s. 70(5.3) doesn't reach it).

- Immediately before Alex's death, December 31, 2026, the policy has lapsed: HoldCo holds no interest in it, so it isn't
  in the value of his shares. They're worth HoldCo's $100,000 of cash, all gain (`sharesGain` $100,000), and the rest is
  shares-at-death-no-spouse's: the estate's T3 $16,452.45, the loss carry-back, `familyShares` $100,000 − $16,452.45 =
  $83,547.55, `toHeirs` with Sam's $50,396.50, $133,944.05.

Without the check that a policy is in force at the death (PlanEstates.policiesAtDeaths), the value took the lapsed
policy at its $45,000 fair market value (`sharesGain` $145,000). The engine agreed with every figure above.
