# A family trust's capital dividends received before the plan, against its loss on a winding-up in it (s. 112(3.2))

Worked from the law before the engine ran (2026-12-03). ITA s. 54 "proceeds of disposition" (j), 84(2), 104(6), (19),
111(8), 112(3.2), read in src/test/resources/law/.

A family trust created June 30, 2020 holds all 100 of OpCo's common shares, their cost $30,100, their paid-up capital
$100; Alex, its only beneficiary, is paid by `EQUAL`. Before the plan (January 1, 2026) it received and kept capital
dividends of $200 a share on them, $20,000 (`opening.dividendsOnTheShares`). OpCo holds $20,100 of cash earning nothing,
has no capital dividend account, GRIP or RDTOH, and closes on June 30, 2027. Inflation nil, Ontario.

## The winding-up (2027)

- OpCo distributes its $20,100: $100 of paid-up capital, the trust's cash, and a $20,000 dividend deemed (s. 84(2)),
  non-eligible (no CDA or GRIP), received by the trust and paid to Alex (s. 104(6)(b), designated s. 104(19): an
  individual, so (a)(ii)(B)).
- The shares are cancelled: proceeds $100 (s. 54 (j)), cost $30,100: a $30,000 loss before s. 112.
- s. 112(3.2)(a) counts "all amounts each of which is a dividend received by the trust on the share", whenever: (i) the
  capital dividends, $20,000, all before the plan; (ii) the loss less the taxable dividends, $30,000 − $20,000 =
  $10,000. The lesser, $10,000, comes off: the loss is $20,000. (b) nil. (Without the opening's figures, (i) would be
  nil and the loss $30,000.)

## 2027 T3

- Income: the $20,000 non-eligible dividend, paid to Alex and deducted.
- A $20,000 capital loss, a $10,000 allowable capital loss with no gain: a net capital loss of $10,000, carried forward.
- Its cash at the year end: the $100 of paid-up capital.

Not checked by hand: Alex's T1s.

The engine then ran and agreed with every figure above.
