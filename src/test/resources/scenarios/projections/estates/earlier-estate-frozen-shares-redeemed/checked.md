Checked when it was made to run (2026-12-07); before, validation/invalid-earlier-estate-frozen-corporation-held-in-part,
the holding refused. Its freeze, dated June 1, 2026 then, is dated January 1, 2026 now, in effect at the death: the plan
has a freeze take effect the first January 1 on or after its date, and one taking effect on the estate's wind-up day is
refused (EarlierEstates.refuseAfterTheWindUp).

Alex, separated from Sam since March 2026, holds all 100 of HoldCo's common shares (cost $100, paid-up capital $100);
HoldCo holds $100,000 cash and earns nothing. Alex freezes HoldCo on January 1, 2026 at $100,000, Sam subscribing $100
for 100 new common shares. Alex dies on December 31, 2026 with no heir to his shares, Sam on December 31, 2027.

HoldCo is held in part by the estate (its frozen shares, Sam's new shares beside them): on January 1, 2027 it redeems
the estate's frozen shares (s. 84(3)) and runs on, Sam's alone. Worked from the law:

- The price: the frozen class's claim, $100,000, which HoldCo's $100,100 covers (Reading 11; the class value at death's
  convention): their value at the death too.
- Paid-up capital $100 (s. 86(2.1)(a), the exchanged shares'): returned; the deemed dividend $99,900 (s. 84(3)(a)),
  non-eligible (no CDA, no general rate income pool: HoldCo earned nothing).
- The estate's proceeds $100 (s. 54 "proceeds of disposition" (j)), its cost $100,000 (s. 70(5)(b)): a loss of $99,900,
  no capital dividend so no stop-loss reduction; not affiliated (no beneficiary in the plan).
- Alex's final return: a gain of $99,900 on the frozen shares ($100,000 less their cost, $100, s. 86(1)(b)), carried
  back against in full (s. 164(6), `LOSS_CARRY_BACK`): its tax on the shares nil.
- HoldCo's 2027: $99,900 non-eligible dividends, $100 paid-up capital returned, $100 left; Sam's new shares worth $100
  at Sam's death, the frozen shares gone (FrozenShares, FreezeRedemptionTracker).
