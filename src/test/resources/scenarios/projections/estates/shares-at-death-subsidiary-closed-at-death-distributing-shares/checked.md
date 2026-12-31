Checked by hand (2026-11-30), worked from the law before the engine ran (s. 70(5)(a), 88(1)(a), (b), (c)(ii), (d)(i),
(d.1), read in src/test/resources/law/), the value at Alex's death and the estate's payout; the shares' tax (the way
taken, the final return and the estate's T3 on the wind-up's dividends) as the engine works it, not checked here.

Alex, single, holds all of HoldCo (100 common shares, paid-up capital nil, cost $80,000), which holds all of OpCo (100
common, paid-up capital nil, cost $80,000), which holds all of SubCo (100 common, paid-up capital nil, cost $50,000).
SubCo has $50,000 of cash, OpCo $30,000, HoldCo nothing; nothing earns anything. OpCo closes on Alex's death, December
31, 2026, wound up into HoldCo under s. 88(1), distributing its SubCo shares to HoldCo as they are; SubCo stays open.

- The plan's closing: OpCo pays its $30,000 to HoldCo and passes it SubCo's shares at their $50,000 cost amount (s.
  88(1)(a)(iii), (c)(ii)). HoldCo's OpCo shares are disposed of for the greater of the lesser of their paid-up capital
  (nil) and OpCo's net cost amount ($30,000 + $50,000), and their $80,000 cost (s. 88(1)(b)): no gain. Nothing is
  taxable in 2026.
- Alex's shares immediately before the death (s. 70(5)(a)): OpCo stands, holding SubCo (the closing on the day of the
  death, docs/model/shares-at-death.md, Conventions). SubCo winds up into OpCo under s. 88(1): its $50,000 to OpCo, no
  deemed dividend (s. 88(1)(d.1)), OpCo's SubCo shares disposed of for their $50,000 cost, no gain; OpCo, then $80,000,
  into HoldCo the same way, no gain. HoldCo's $80,000 is what Alex's shares are worth: their cost, `sharesGain` nil.
- The estate's wind-up the day after (2027): OpCo is dissolved; SubCo is HoldCo's from the day after the closing (s.
  88(1)(a)), at the $50,000 cost amount, and winds up into it: no gain. HoldCo has $30,000 + $50,000 = $80,000, paid out
  to the estate: `shares` $80,000.00.

Once the engine ran: it agreed with every figure above. Without the estate's wind-up taking SubCo as HoldCo's from the
day after, SubCo, still entered as OpCo's, was in no group the estate wound up, and the estate was paid $30,000.
