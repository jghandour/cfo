# A person's loss on a closing corporation's shares, less the funding dividends drawn on them in the plan (s. 112(3)(a))

Worked from the law (2026-12-03); the funding draws' days and sizes read from the engine's run, the rest by hand. ITA s.
54 "proceeds of disposition" (j), 83(2), 84(2), 112(3)(a), (3.01), read in src/test/resources/law/.

Alex holds all 100 of OpCo's common shares, their cost $25,100, their paid-up capital $100. His $10,000 a year of living
costs are drawn from OpCo as non-eligible dividends, its only source; he has no cash of his own. OpCo holds $30,100 of
cash earning nothing, opens with a $20,000 capital dividend account, and closes on June 30, 2027. Alex dies in 2027.

## The plan's draws

- January 1, 2026 and January 1, 2027: $10,000 each, non-eligible, received by Alex on his shares (his T5s from OpCo:
  $10,000 of non-eligible dividends each year). OpCo is left with $10,100.

## The winding-up

- OpCo distributes its $10,100 to Alex: $100 of paid-up capital and a $10,000 capital dividend (within its $20,000 CDA,
  s. 83(2)).
- His 100 shares cancelled: proceeds $100 (s. 54 (j)), cost $25,100: a $25,000 loss before s. 112(3).

## s. 112(3)(a)

- (i) the capital dividends he received on the shares: the winding-up's $10,000. None is left out by (3.01): he holds
  every share of the only class, so (a) fails.
- (ii) the loss less the taxable dividends he received on them: $25,000 less the plan's $20,000 of draws, $5,000.
- The lesser, $5,000, comes off: the loss is $20,000. (Counting only the winding-up's, (ii) would be $25,000 and (i) the
  lesser: a $15,000 loss.)

## 2027 T1

- Schedule 3: the shares' loss, -$20,000 (`sharesGainOrLoss`).
