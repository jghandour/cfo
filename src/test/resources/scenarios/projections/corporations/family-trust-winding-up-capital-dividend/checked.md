# A family trust's loss on its corporation's winding-up, less the capital dividend it kept (s. 84(2), s. 112(3.2))

Worked from the law before the engine ran (2026-12-03). ITA s. 54 "proceeds of disposition" (j), 83(2), 84(2), 104(6),
(19), 111(8), 112(3.2), read in src/test/resources/law/. The projection's form of the T3 calculator's
`estate-tax/t3-winding-up-stop-loss`.

A family trust created June 30, 2020 (no s. 104(4) day in the plan) holds all 100 of OpCo's common shares, their cost
$30,100, their paid-up capital $100; Alex, its only beneficiary, is paid by `EQUAL`. OpCo holds $20,100 of cash earning
nothing, opens with a $20,000 capital dividend account and nothing else, and closes on June 30, 2027. Inflation nil,
Ontario.

## The winding-up (2027)

- OpCo distributes its $20,100. s. 84(2): $100 reduces the paid-up capital and returns to the trust's cash; the rest,
  $20,000, is a dividend deemed received by the trust on the shares, all of it a capital dividend (s. 83(2), its CDA),
  which the trust keeps (docs/model/trusts.md). Nothing is paid to Alex.
- The shares are cancelled: proceeds $100 (s. 54 (j)), cost $30,100: a $30,000 loss before s. 112.
- s. 112(3.2) (the trust didn't acquire the shares because of s. 104(4)): (a) the lesser of (i) the capital dividends
  received on the shares, $20,000, and (ii) the loss less the taxable dividends, $30,000 − $0 = $30,000 (no graduated
  rate estate: (iii) nil): $20,000; (b) nil. The loss: $30,000 − $20,000 = $10,000.

## 2027 T3

- No income (the capital dividend isn't income), no payout.
- A $10,000 capital loss, a $5,000 allowable capital loss with no gain: a net capital loss of $5,000 (s. 111(8)),
  carried forward. Tax nil.
- Its cash at the year end: the $20,000 capital dividend and the $100 of paid-up capital, $20,100.

Not checked by hand: Alex's T1s.

The engine then ran and agreed with every figure above.
