# A family trust's loss on its corporation's winding-up, less the dividends it designated to a corporate beneficiary (s. 112(3.2)(b))

Worked from the law before the engine ran (2026-12-04). ITA s. 54 "proceeds of disposition" (j), 84(2), 104(6), (19),
(24), 111(8), 112(1), (3.2), 186(1)(b), (2), (4)(a), read in src/test/resources/law/. A winding-up rather than a
rollout: a family trust's rollout at a loss is always suspended (s. 40(3.4)(a)), so its reduction shows only where the
loss is released; a winding-up's isn't.

A family trust created June 30, 2020 (no s. 104(4) day in the plan) holds all 100 of OpCo's common shares, their cost
$80,100, their paid-up capital $100. Its allocation is `EQUAL` between Alex and HoldCo, all of whose shares Alex holds.
OpCo holds $100,100 of cash earning nothing and no refundable tax; it pays the trust a $100,000 non-eligible dividend on
June 30, 2026, and closes on June 30, 2027. Inflation nil, Ontario.

## 2026

- The trust pays each beneficiary $50,000 the day it's received (s. 104(24)), deducted (s. 104(6)(b)) and designated
  non-eligible (s. 104(19)): T3 taxable income nil. HoldCo's slip box 23 $50,000, its gross-up and credit boxes blank
  (box 18 a corporation).
- HoldCo: a taxable dividend of $50,000 received from OpCo on its share (s. 104(19)), line 320 $50,000 (s. 112(1)),
  taxable income nil. Connected through the trust (s. 186(2), (4)(a), as in `family-trust-corporate-beneficiary`): Part
  IV its share of OpCo's dividend refund, nil (no refundable tax). Its `dividendsReceived` $50,000 non-eligible, its
  cash $50,000.
- OpCo's cash at the year end $100.

## The winding-up (2027)

- OpCo distributes its $100: all of it reduces the paid-up capital (s. 84(2): no dividend) and returns to the trust's
  cash. Nothing is paid out.
- The shares are cancelled: proceeds $100 (s. 54 (j)), cost $80,100: an $80,000 loss before s. 112.
- s. 112(3.2) (no s. 104(4) day, so not (3.3)): (a) the lesser of (i) the capital dividends received on the shares, nil,
  and (ii): nil; (b) the taxable dividends received on the shares and designated under s. 104(19) to a beneficiary that
  was a corporation: HoldCo's $50,000. Alex's $50,000, designated to an individual, is only in (a)(ii)(B). The loss:
  $80,000 − $50,000 = $30,000.

## 2027 T3

- No income, no payout.
- A $30,000 capital loss, a $15,000 allowable capital loss with no gain: a net capital loss of $15,000 (s. 111(8)),
  carried forward. Tax nil.
- Its cash at the year end: the $100 of paid-up capital.

Not checked by hand: Alex's T1s, his estate.

The engine then ran and agreed with every figure above.
