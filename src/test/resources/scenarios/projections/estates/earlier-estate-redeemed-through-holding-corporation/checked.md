Checked by hand when added (2026-12-07), worked from the law before the engine ran:
earlier-estate-redeemed-heirs-in-plan with Sam's 70 shares of Sam Designs held by Sam Holdings, all Sam's, so Sam
controls Sam Designs through it.

Alex and Sam were common-law partners from 2000 until they separated in 2010 (neither each other's common-law partner
nor related since, s. 248(1) "common-law partner", 251(6)(b); no gift revoked), so Sam, in the plan, is the heir to
Alex's estate. Alex owns 30 of Sam Designs' 100 common shares (cost and paid-up capital nil), Sam Holdings the other 70;
Sam owns all of Sam Holdings, which has nothing else. Alex dies on December 31, 2026 with no spouse to inherit his
shares (s. 70(5)); on January 1, 2027 Sam Designs redeems his estate's 30 shares (s. 84(3)).

- Sam Designs and Sam Holdings are associated (s. 256(1)(a): Sam Holdings controls Sam Designs, holding 70 of its 100
  shares, and all of them from the redemption); Sam Holdings has no income, so the business limit goes to Sam Designs
  whole (the policy's `LARGEST_INCOME_FIRST`). Sam Designs' 2026 is earlier-estate-redeemed-heirs-in-plan's: $250,000 of
  active business income, tax $29,239 (federal 9%, $22,500; Ontario 11.5% less its small business deduction at 8.3% to
  June 30 and 9.3% from July 1, $6,739), net assets $220,761, no GRIP, no CDA, nothing paid.
- The price: 30% of $220,761 = $66,228.30, all a non-eligible deemed dividend; Alex's gain at the death $66,228.30; the
  estate's loss $66,228.30, no stop-loss reduction.
- Affiliated immediately after: Sam, the estate's majority-interest beneficiary (its only heir, s. 251.1(3)), controls
  Sam Holdings (all its shares) and through it Sam Designs (Sam Holdings holds every voting share left): "controlled" is
  "directly or indirectly in any manner whatever" (s. 251.1(3)), so Sam controls Sam Designs (s. 251.1(1)(b)(i)) and the
  estate is affiliated with it (s. 251.1(1)(g)): its loss is nil but for the part carried back (s. 40(3.6), (3.61)).
- `LOSS_CARRY_BACK` carries all $66,228.30 back: nothing denied, the final return's net gain on the shares nil; the
  estate's figures are earlier-estate-redeemed-heirs-in-plan's (its tax $8,178.29, $58,050.01 in `netWorth.estates` at
  the end of 2027). The affiliation moves no figure the response shows (the whole loss carried back either way);
  `AffiliationsTest` pins it, and this plan, once refused in part, runs.

The engine agreed on every figure above. The plan once failed here: the shares at death call sent Sam Holdings as a
corporate holder of the redeeming corporation, which the calculator refuses (a holder its request would wind up); a
redeeming corporation pays its holders nothing and isn't wound up, so its corporate holders are now sent as holders
outside the request, and no corporation holding it is added to the call.
