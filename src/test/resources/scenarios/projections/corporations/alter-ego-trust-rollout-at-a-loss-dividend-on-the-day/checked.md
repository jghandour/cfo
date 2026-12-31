# A rollout at a loss on the day of a capital dividend: the dividend received on the shares the trust keeps (s. 112(3.3))

Worked from the law before the engine ran (2026-12-03), for the trust's figures (the T3s and the distribution); the
household's (Sam's returns, the heirs' figures) are read from the engine. ITA s. 38(b), 40(3.3), (3.4), 83(2), 104(4),
107(2.1), (4.1), 111(1)(b), (8), 112(3.2), (3.3), 251.1, read in src/test/resources/law/. alter-ego-trust-rollout-at-a-
loss-after-death's plan (Alex's alter ego trust, settled January 1, 2020, holds all 100 of OpCo's common shares; a
grandparent's $100 gift on s. 75(2)(a)(ii)'s terms bought them; Alex the income beneficiary, Sam and Kit capital
beneficiaries only; OpCo's investments, $75,000 at a $75,000 cost, lose 20% a year; Alex dies December 31, 2026), with:
the trust's cost of the shares $70,000; OpCo also holds $10,000 of cash earning nothing and opens with a $10,000 capital
dividend account; on March 31, 2028 the trust distributes half the shares, 50, to Sam alone, and OpCo pays a $10,000
capital dividend (s. 83(2)) on its common shares that day.

## Alex's death (December 31, 2026)

- s. 104(4)(a): deemed disposed of at fair market value at the end of the day, valued at the year's end: OpCo wound up
  with its investments at $75,000 x 0.8 = $60,000 (a capital loss, no tax) and its $10,000 of cash: $70,000. Cost
  $70,000: no gain (nil). Reacquired at $70,000 immediately after the day. 2026's T3: nil.

## The distribution and the dividend (March 31, 2028)

- s. 107(4.1) and (2.1), as in alter-ego-trust-rollout-at-a-loss-after-death: fair market value, valued at the year end
  before (December 31, 2027): investments $60,000 x 0.8 = $48,000 and the cash $10,000, $58,000 for the 100 shares. The
  50 distributed: proceeds $29,000, cost $35,000, a $6,000 loss; Sam's cost $29,000.
- Sam isn't affiliated with the trust (as there: Sam and Kit the capital beneficiaries alive that day, 50% each, neither
  a majority-interest beneficiary, s. 251.1(3)): s. 40(3.4) doesn't suspend it.
- The capital dividend that day: the Act orders nothing within a day; the distribution comes first on its day
  (docs/model/estate-tax.md), so Sam, holding the 50 distributed shares from the rollout's day, receives $5,000 on them,
  and the trust $5,000 on the 50 it keeps, which it keeps (s. 83(2)).
- s. 112(3.3): the trust acquired the shares because of s. 104(4) (at the end of December 31, 2026), and disposes of
  them after. (a)(i): the capital dividends received by the trust after that time on the shares disposed of: none (the
  March 31, 2028 one was received on the shares it kept); (b) nil (nothing designated to a corporation). The loss stays
  $6,000. Counting that day's dividend on the distributed shares too would give (a) the lesser of $5,000 and the $6,000
  loss (less (iii), half the lesser of the loss and the day's nil gain: nil): a $1,000 loss.

## 2028 T3

- The $5,000 capital dividend isn't income. Capital loss $6,000, allowable (s. 38(b), 1/2) $3,000; no gains: net income
  nil, tax nil; a net capital loss of $3,000 carried forward (s. 111(1)(b), (8)).
- 2027's T3: nil.

The engine then ran and agreed with every figure above: the 2028 T3 a $3,000 net capital loss, nil tax, the trust's
$5,000 of cash; Sam $5,000 of capital dividends from OpCo.
