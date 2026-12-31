# A person's loss on a closing corporation's shares of two classes, less a dividend on no class shared over them (s. 112(3)(a))

Worked from the law before the engine ran (2026-12-03). ITA s. 54 "proceeds of disposition" (j), 83(2), 84(2),
88(2)(b)(i), 112(3)(a), read in src/test/resources/law/; the dividend on no class shared over the classes by the
convention in docs/model/corporations.md.

Alex holds all of OpCo's shares: 100 common (cost $30,100, paid-up capital $100) and 10 preferred redeemable for $5,000
(cost $6,000, paid-up capital $1,000). OpCo holds $42,100 of cash earning nothing, opens with a $20,000 capital dividend
account, and closes on June 30, 2027. On July 1, 2026 it pays Alex a $22,000 non-eligible dividend declared on no class
(an income from it).

## The 2026 dividend, by class

- Alex holds 110 shares that day: 100 common, 10 preferred. The $22,000 shared by them: $20,000 on the common, $2,000 on
  the preferred.
- OpCo is left with $20,100.

## The winding-up

- The preferred class is paid its $5,000 redemption value: $1,000 of paid-up capital, a $4,000 dividend (s. 84(2)).
- The common class the rest, $15,100: $100 of paid-up capital, a $15,000 dividend.
- The $19,000 of dividends is within the $20,000 account: all capital (s. 83(2)), $4,000 on the preferred, $15,000 on
  the common (s. 88(2)(b)(i)).

## s. 112(3)(a), share by share

- Preferred: proceeds $1,000, cost $6,000, a $5,000 loss; (i) $4,000, (ii) $5,000 less $2,000, $3,000: $3,000 off, a
  $2,000 loss.
- Common: proceeds $100, cost $30,100, a $30,000 loss; (i) $15,000, (ii) $30,000 less $20,000, $10,000: $10,000 off, a
  $20,000 loss.
- Together $22,000.

## 2027 T1

- Schedule 3: the shares' loss, -$22,000 (`sharesGainOrLoss`).
