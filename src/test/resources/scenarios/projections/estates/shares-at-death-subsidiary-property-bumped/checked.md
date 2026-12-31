Checked by hand (2026-11-11), worked from the law before the engine ran: the hypothetical wind-up at a death, a
subsidiary distributing its property to its parent under s. 88(1), the parent's cost of it bumped (ITA s. 88(1)(a), (b),
(c), (d)(i), (i.1), (ii), (iii), (d.1), 87(2)(aa), (z.1), 112(3), 129(1), 186(1)(b), read in src/test/resources/law/;
the corporate rates as the corporate tax model (CorporateTaxModel) works them). The plan's `lastAcquiredControl`, on
HoldCo's entry among OpCo's shareholders, becomes the wind-up request's.

Alex, 50, single, no other income, holds all of HoldCo (100 common shares, paid-up capital nil, cost $100,000), which
holds all of OpCo (100 common shares, paid-up capital nil), bought for $110,000 (their cost) when OpCo's investments,
held since, were worth $100,000 at a $40,000 cost. They're still worth $100,000 at a $40,000 cost; HoldCo has nothing
else. Nothing earns anything; no notional accounts. Alex dies at the end of 2026; the corporations wind up the day
after, in 2027.

OpCo winds up into HoldCo under s. 88(1) (HoldCo holds every share), so either way is open:

- (A) OpCo sells its investments: a $60,000 gain, $30,000 taxable, Part I at 50.1667% $15,050.00, its non-eligible RDTOH
  $9,200.00 (30⅔%), its CDA $30,000. It pays $30,000 as a capital dividend and the rest non-eligible, $54,950 plus the
  refund, $9,200: $94,150.00 to HoldCo. HoldCo, connected, pays the refund's $9,200.00 as Part IV (s. 186(1)(b)), its
  RDTOH; it has no gain or loss on OpCo's shares (s. 88(1)(b): disposed of at their cost). It pays out $94,150 −
  $9,200 + $9,200 (its refund on $64,150 of non-eligible dividends) = $94,150.00.
- (B) OpCo distributes its investments to HoldCo at their $40,000 cost amount (s. 88(1)(a), (c)), selling nothing. The
  bump ((d)): HoldCo's $110,000 cost of the shares less OpCo's $40,000 net cost amount ((d)(i)) and no dividends on them
  ((d)(i.1)), $70,000 ((d)(iii)), within $100,000 − the greater of $40,000 and $40,000 = $60,000 ((d)(ii)): $60,000.
  HoldCo's cost of the investments is $100,000, so its wind-up's sale gains nothing: no Part I, no RDTOH, no CDA. Its
  OpCo shares are disposed of for the greater of nil (the lesser of their paid-up capital and the $40,000) and their
  $110,000 cost (s. 88(1)(b)): no gain. It pays out all $100,000 as non-eligible dividends, no refund: $100,000.00.

(B) pays HoldCo's holder $5,850.00 more, so the wind-up takes it (docs/model/shares-at-death.md, Conventions). Alex's
shares are worth $100,000.00, their cost: no gain on the final return. The pipeline pays the estate its note with no tax
and no refund kept (HoldCo has no RDTOH): `shares` and `secondaryWill` $100,000.00, `sharesWay` PIPELINE, `taxOnShares`
nil. Without the bump, (B) would pay $94,150.00 too, no more than (A), and the wind-up would take (A).

Once the engine ran: it agreed with every figure above.
