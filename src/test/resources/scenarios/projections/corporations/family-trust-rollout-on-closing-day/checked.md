# A family trust's rollout on its corporation's closing day, then the winding-up of what it kept (s. 107(2), s. 84(2), s. 112(3.2))

Worked from the law before the engine ran (2026-12-03). ITA s. 54 "proceeds of disposition" (j), 83(2), 84(2), 107(2),
111(8), 112(3.2), read in src/test/resources/law/.

family-trust-winding-up-capital-dividend's plan: a family trust created June 30, 2020 holds all 100 of OpCo's common
shares, their cost $30,100, their paid-up capital $100; Alex, its only beneficiary. OpCo holds $20,100 of cash, opens
with a $20,000 capital dividend account, and closes on June 30, 2027. On the same day the trust distributes half its
OpCo shares to Alex (`rollout`, share 0.5).

## The order on June 30, 2027

s. 84(2) deems the dividend on a winding-up's distribution "to have been received at that time by each person who held
any of the issued shares at that time": whoever holds the shares at the distribution. The Act orders nothing within a
day; the plan's convention does (docs/model/projection.md: a corporation closing on a day stands through it, dissolved
by its end; a rollout's beneficiary holds the shares from its day, Shareholders): the rollout first, then the
winding-up's distribution, which cancels what each holder then holds. So Alex holds 50 shares and the trust 50 at the
distribution.

## The rollout

- s. 107(2): no s. 75(2) property, a family trust's capital beneficiary: at the cost amount, half of $30,100, $15,050;
  Alex's cost the same; no gain or loss to the trust.

## The winding-up

- OpCo distributes its $20,100: $100 of paid-up capital and a $20,000 capital dividend (its CDA, s. 83(2)), each half to
  the trust and half to Alex: the trust $50 of paid-up capital (its cash) and a $10,000 capital dividend, kept.
- The trust's 50 shares cancelled: proceeds $50 (s. 54 (j)), cost $15,050: a $15,000 loss before s. 112.
- s. 112(3.2)(a): the lesser of (i) the capital dividends received on those shares, $10,000, and (ii) the loss less the
  taxable dividends on them, $15,000: $10,000. The loss: $5,000.

## 2027 T3

- No income; a $5,000 capital loss, a $2,500 allowable capital loss with no gain: a net capital loss of $2,500. Tax nil.
- Its cash at the year end: the $10,000 capital dividend and $50 of paid-up capital, $10,050.

## Alex's 2027 T1 (s. 112(3)(a), worked from the law before the engine applied it: the figure stood here as its gap)

- His 50 shares cancelled: proceeds $50 (s. 54 (j)), cost $15,050 (s. 107(2)): a $15,000 loss before s. 112(3). The
  trust's dividends before the rollout were the trust's, not received by him.
- s. 112(3)(a): he is an individual; the lesser of (i) the capital dividends he received on the shares, the winding-up's
  $10,000 (a qualified dividend, s. 112(6.1)(a), but (3.01)(a) isn't established: he holds half of the only class), and
  (ii) the loss less the taxable dividends he received on them, $15,000 less nil: $10,000. The loss: $5,000.
- Schedule 3 line 13200: -$5,000; no gain in the year, so a $2,500 net capital loss of 2027 carried forward.

The engine then ran and agreed with every figure above (Alex's T1 once s. 112(3)(a) was applied to a person's loss on a
closing).
