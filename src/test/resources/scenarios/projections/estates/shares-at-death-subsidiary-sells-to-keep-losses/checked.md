Checked by hand (2026-11-11), worked from the law before the engine ran: the hypothetical wind-up at a death keeps the
built way out of an s. 88(1) subsidiary (it sells its investments and pays out) where distributing its property would
leave the parent's holders less (ITA s. 88(1)(a), (c), (1.1), (1.2), 87(2)(aa), (z.1), 111(1)(b), 83(2), 129(1),
186(1)(b), read in src/test/resources/law/; the corporate rates as the corporate tax model (CorporateTaxModel) works
them).

Alex, 50, single, no other income, holds all of HoldCo (100 common shares, paid-up capital nil, cost $100,000), which
holds all of OpCo (no shares entered: one share, its cost and paid-up capital nil) and nothing else. OpCo holds
investments worth $100,000 at a $40,000 cost and $30,000 of net capital losses from before the plan. Nothing earns
anything. Alex dies at the end of 2026; the corporations wind up the day after, in 2027.

OpCo winds up into HoldCo under s. 88(1) (HoldCo holds every share), so either way is open:

- (A) OpCo sells: a $60,000 gain, $30,000 taxable, all of it deducted by its $30,000 of net capital losses (s.
  111(1)(b)): no tax, its CDA $30,000. It pays HoldCo $100,000, $30,000 as a capital dividend (s. 83(2)) and $70,000
  non-eligible; HoldCo, connected, pays no Part IV (OpCo has no refund, s. 186(1)(b)), its CDA $30,000, no gain or loss
  on OpCo's shares (proceeds the paid-up capital returned, nil). It pays out the same: $30,000 capital, $70,000
  non-eligible, $100,000.00.
- (B) OpCo distributes its investments to HoldCo at their cost amount, $40,000 (s. 88(1)(a), (c)); its net capital
  losses are HoldCo's only in its years beginning after the winding-up began (s. 88(1.1), (1.2)), so none reach the
  wind-up. HoldCo's wind-up sells them: a $60,000 gain, $30,000 taxable, Part I at 50.1667% $15,050.00, its non-eligible
  RDTOH $9,200.00, its CDA $30,000. It has $84,950, pays $30,000 capital and the rest non-eligible, $54,950 plus the
  refund, $9,200: $94,150.00.

(A) pays HoldCo's holder $5,850.00 more, so the wind-up keeps it (docs/model/shares-at-death.md, Conventions). Alex's
shares are worth $100,000.00, their cost: no gain on the final return. The pipeline pays the estate its note with no tax
and no refund kept (HoldCo has no RDTOH); every other way taxes the $70,000 of non-eligible dividends in the estate.
`shares` and `secondaryWill` $100,000.00, `sharesWay` PIPELINE, `taxOnShares` nil. The engine took (A) before this
change too.
