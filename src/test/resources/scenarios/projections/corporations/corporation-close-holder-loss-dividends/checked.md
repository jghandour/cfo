Checked by hand (2026-11-11), worked from the law before the engine ran: a holder corporation's loss on the shares a
closing corporation pays up, less the dividends it received on them (ITA s. 112(3)(b)); read in src/test/resources/law/.

corporation-close-classes-paid-up-capital without OpCo's RDTOH, closing on June 30, 2027 (Alex lives to 2028), with a
$6,000 non-eligible dividend on class A on December 1, 2026, and HoldA's class A shares having received $4,000 of
taxable dividends before the plan (`dividendsReceivedBefore`).

- 2026: OpCo has no income, no tax and no RDTOH, so no refund. Its $6,000 dividend leaves it $94,000, above its $90,000
  of stated capital (OBCA s. 38(3)(b)), all paid. HoldA deducts it (s. 112(1)); connected, its Part IV is its share of
  OpCo's refund, nil (s. 186(1)(b)).
- 2027: OpCo pays up its $94,000 (no tax, no refund), every share alike: $47,000 a class. Class A's all returns paid-up
  capital (less than its $90,000), so HoldA's $47,000 is capital returned, no dividend; class B's is a $47,000
  non-eligible dividend to HoldB (deducted, no Part IV). s. 88(1) doesn't apply (no holder owns 90% of each class).
- HoldA's loss: proceeds $47,000 (s. 54 "proceeds of disposition" (j)) against a $90,000 cost, $43,000, less the taxable
  dividends deductible under s. 112 it received on the shares, $4,000 before the plan and $6,000 in 2026 (s.
  112(3)(b)(i)): $33,000. s. 112(3.01) doesn't leave them out: HoldA with HoldB, related to it (both controlled by Alex,
  s. 251(2)(c)(i)), owns more than 5% of each class. Its allowable half, $16,500 (s. 38(b)), meets no gain: HoldA's 2027
  net capital loss carried forward $16,500, Schedule 4's capital losses $33,000, no tax.
- HoldB: proceeds nil against a nil cost, no gain.

Not checked by hand: 2028 (Alex's death and the holding companies' values at it).

Once the engine ran: it agreed with every figure above.
