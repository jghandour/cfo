Checked by hand (2026-11-11), worked from the law before the engine ran: shares-at-death-subsidiary-property-bumped with
half of the investments OpCo owned when HoldCo last acquired control of it sold since (ITA s. 88(1)(c), (d)(ii), read in
src/test/resources/law/; the corporate rates as that scenario works them).

When HoldCo bought OpCo, its investments were worth $140,000 at an $80,000 cost (`lastAcquiredControl`); they're one
pool, now worth $100,000 at a $40,000 cost, nothing bought since, so half of what OpCo owned then is still held. Only
property owned "without interruption" since control was last acquired is bumped (s. 88(1)(c)), and (d)(ii)'s A and B are
that property's value and cost amount then: $70,000 and $40,000. Alex's cost of HoldCo's shares is $97,075.

- (A) OpCo sells its investments: as in shares-at-death-subsidiary-property-bumped (its cost is $40,000 either way),
  HoldCo pays out $94,150.00.
- (B) OpCo distributes them at their $40,000 cost amount. The bump: $110,000 less the $40,000 net cost amount and no
  dividends, $70,000 ((d)(i)), within $70,000 − the greater of $40,000 and $40,000 = $30,000 ((d)(ii)): $30,000.
  HoldCo's cost of the investments is $70,000; its wind-up's sale gains $30,000, $15,000 taxable: Part I at 50⅙%
  $7,525.00, its non-eligible RDTOH $4,600.00 (30⅔%), its CDA $15,000. It pays $15,000 as a capital dividend and the
  rest non-eligible, $100,000 − $7,525 = $92,475 plus the refund, $4,600 (within 38⅓% of $82,075): $97,075.00.

(B) pays more, so the wind-up takes it. Alex's shares are worth $97,075.00, their cost: no gain on the final return
(`sharesGain` and `taxOnShares` nil). With the figures at control unscaled (the whole $140,000 and $80,000), the bump
would be $140,000 − $80,000 = $60,000, HoldCo would pay out $100,000.00 and Alex's shares would gain $2,925.

Once the engine ran: it agreed. Worked after it ran: the heirs' `shares` and `secondaryWill` are $92,475.00, the
pipeline's: its note repaid out of HoldCo's cash, no dividend, so HoldCo keeps no refund: the $97,075 less the $4,600
refund only a dividend would have brought (docs/model/shares-at-death.md, Given distributions, Part III.1, and
refund-kept settlement).
