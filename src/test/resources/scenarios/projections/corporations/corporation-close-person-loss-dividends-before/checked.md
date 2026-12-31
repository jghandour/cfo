# A person's loss on a closing corporation's shares, less the dividends received on them before the plan and on the winding-up (s. 112(3)(a))

Worked from the law before the engine ran (2026-12-03). ITA s. 54 "proceeds of disposition" (j), 83(2), 84(2),
112(3)(a), (3.01), (6.1), read in src/test/resources/law/.

Alex holds all 100 of OpCo's common shares, their cost $30,100, their paid-up capital $100. Before the plan he received
$3,000 of capital dividends and $12,000 of taxable dividends on them (`capitalDividendsReceivedBefore`,
`taxableDividendsReceivedBefore`). OpCo holds $20,100 of cash, opens with a $20,000 capital dividend account, and closes
on June 30, 2027.

## The winding-up

- OpCo distributes its $20,100 to Alex: $100 of paid-up capital and a $20,000 capital dividend (its CDA, s. 83(2)).
- His 100 shares cancelled: proceeds $100 (s. 54 (j)), cost $30,100: a $30,000 loss before s. 112(3).

## s. 112(3)(a)

- (i) the capital dividends he received on the shares: $3,000 before the plan and the winding-up's $20,000, $23,000.
  None is left out by (3.01): he holds every share of the only class, so (a) fails.
- (ii) the loss less the taxable dividends he received on them: $30,000 less $12,000, $18,000.
- The lesser, $18,000, comes off: the loss is $12,000.

## 2027 T1

- Schedule 3 line 13200: -$12,000.
- The $20,000 capital dividend is not income.
