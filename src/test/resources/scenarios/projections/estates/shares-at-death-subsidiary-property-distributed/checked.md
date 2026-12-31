Checked by hand (2026-11-11), worked from the law before the engine ran: the hypothetical wind-up at a death takes the
s. 88(1) way out of a subsidiary whose property distributed to its parent leaves the parent's holders more (ITA s.
88(1)(a), (b), (c), (d)(i), (d.1), 87(2)(aa), (z.1), 89(6), 111(1)(b), 129(1), 186(1)(b), read in
src/test/resources/law/; the corporate rates as the corporate tax model (CorporateTaxModel) works them).

Alex, 50, single, no other income, holds all of HoldCo (100 common shares, paid-up capital nil, cost $140,000), which
holds all of OpCo (no shares entered: one share, its cost and paid-up capital nil). OpCo holds bonds worth $40,000 at a
$100,000 cost; HoldCo holds investments worth $100,000 at a $40,000 cost. Nothing earns anything; no notional accounts.
Alex dies at the end of 2026; the corporations wind up the day after, in 2027.

OpCo winds up into HoldCo under s. 88(1) (HoldCo holds every share), so either way is open:

- (A) OpCo sells its bonds: a $60,000 capital loss, its own net capital loss of $30,000 with no gains to carry back to
  (s. 111(1)(b): it had none in 2026), so lost. It pays HoldCo its $40,000, no paid-up capital, a non-eligible dividend;
  HoldCo, connected, pays no Part IV (OpCo has no refund, s. 186(1)(b)), and has no gain or loss on OpCo's shares
  (proceeds the paid-up capital returned, nil, s. 54 (j)). HoldCo sells its investments: a $60,000 gain, $30,000
  taxable; Part I at 50.1667% (38% − 10% + 10⅔% federal, 11.5% Ontario) $15,050.00, its non-eligible RDTOH $9,200.00
  (30⅔%), its CDA $30,000. It has $140,000 − $15,050 = $124,950, pays $30,000 as a capital dividend and the rest
  non-eligible, $94,950 plus the refund, min($9,200, 38⅓% of the dividends) = $9,200: $134,150.00 paid out.
- (B) OpCo distributes its bonds to HoldCo at their cost amount, $100,000 (s. 88(1)(a), (c)), selling nothing, no
  dividend (s. 88(1)(d.1)). HoldCo's wind-up sells both: $60,000 gain less $60,000 loss, nothing taxable, no Part I, no
  RDTOH, no CDA. Its OpCo shares are disposed of for the greater of the lesser of their paid-up capital (nil) and the
  net cost amount, and their cost (nil) (s. 88(1)(b), (d)(i)): no gain. It pays out all $140,000 as non-eligible
  dividends, no refund: $140,000.00.

(B) pays HoldCo's holder $5,850.00 more, so the wind-up takes it (docs/model/shares-at-death.md, Conventions). Alex's
shares are worth $140,000.00, their cost: no gain on the final return. The pipeline pays the estate its note with no tax
and no refund kept (HoldCo has no RDTOH); every other way taxes the $140,000 of dividends in the estate. `shares` and
`secondaryWill` $140,000.00, `sharesWay` PIPELINE, `taxOnShares` nil.

Before this change the engine took (A): `shares` $124,950.00 (the $134,150.00 payout less the $9,200.00 refund the
pipeline keeps in HoldCo), `sharesGain` −$5,850.00.
