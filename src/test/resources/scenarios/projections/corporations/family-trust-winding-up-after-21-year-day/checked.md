# A family trust's shares cancelled on its corporation's winding-up, after its 21-year day (s. 84(2), s. 112(3.3))

Worked from the law before the engine ran (2026-12-03). ITA s. 54 "proceeds of disposition" (j), 83(2), 84(2), 104(4),
(6), (19), (24), 111(1)(b), 112(3.3), read in src/test/resources/law/.

A family trust created June 30, 2006 holds all 100 of OpCo's common shares, their cost $100, their paid-up capital $100;
Alex, its only beneficiary, is paid by `EQUAL`. OpCo holds $400,100 of cash earning nothing, opens with a $40,000
capital dividend account and nothing else (no GRIP, no RDTOH), and closes on June 30, 2028. Inflation nil, Ontario.

## The 21-year day (June 30, 2027)

- s. 104(4)(b)(i): the trust is deemed to dispose of the shares at the end of the day at their fair market value and to
  reacquire them immediately after at the same amount. Valued at the year end before (docs/model/trusts.md, Conventions:
  a mid-year day takes the year end before): OpCo wound up then pays out its $400,100, all to the trust: $400,100.
- The gain: $400,100 − $100 = $400,000, the trust's own (no s. 75(2) property), on its 2027 T3; its cost after,
  $400,100.

## The winding-up (June 30, 2028)

- OpCo distributes its $400,100. s. 84(2): the dividend deemed is what's distributed past the reduction of the paid-up
  capital, $400,100 − $100 = $400,000, received by the trust, the holder of the shares, on the day. OpCo elects its
  $40,000 of CDA under s. 83(2) (a capital dividend, which the plan's trusts keep, docs/model/trusts.md) and the rest,
  $360,000, is a non-eligible dividend (no GRIP), paid that day to Alex (s. 104(24), (6)(b), designated s. 104(19)).
- The $100 of paid-up capital returned is the trust's cash.
- The shares are cancelled: proceeds of disposition the $100 (s. 54 (j) leaves the deemed dividend out), their cost
  amount $400,100 (the 21-year day's reacquisition): a $400,000 loss before s. 112.
- s. 112(3.3) (not (3.2): the trust acquired the shares "because of subsection 104(4)" on June 30, 2027), on the
  dividends received on the shares after that time: (a) the amount by which the lesser of (i) the capital dividends,
  $40,000, and (ii) the loss less the taxable dividends ($400,000 − $360,000 = $40,000), $40,000, exceeds (iii) half the
  lesser of (A) the loss, $400,000, and (B) the 21-year day's capital gain on the shares, $400,000: $200,000. $40,000
  doesn't exceed $200,000: nil. (b): no dividend designated to a corporation, partnership or trust: nil. The loss stays
  $400,000.

## 2028 T3

- Income: the $360,000 non-eligible dividend (grossed up on the T3 as its income), all of it paid to Alex and deducted
  (s. 104(6)(b)); the capital dividend isn't income.
- Its capital loss: $400,000, an allowable capital loss of $200,000 with no taxable capital gain in the year: a net
  capital loss of $200,000 (s. 111(8)), carried forward.
- Its cash at the year end: the $40,000 capital dividend kept and the $100 of paid-up capital, less what it paid of its
  tax.

Not checked by hand: Alex's T1s and the 2027 T3's tax (the T3 calculator's).

The engine then ran and agreed with every figure above.

## The 2028 loss carried back (2026-12-05)

s. 111(1)(b), read in src/test/resources/law/: the 2028 net capital loss, $200,000, may be deducted in "the 3 taxation
years preceding" it. The trust filed 2026 and 2027 in the plan; 2026 had no taxable capital gain, 2027 the 21-year
day's, all its own. Carried back to 2027 (T3A), at the same one-half rate (s. 111(1.1)), line 35 takes all $200,000:
none is left to carry forward. The refund, 2027's tax as filed less its tax refiled with the loss, $72,452.68, comes
with the 2028 balance (paid on March 31, 2029, after the plan); `lossCarryBack` shows both. The refiled 2027 tax is the
T3 calculator's (its minimum tax on the gain is why the refund is less than 2027's tax): not checked by hand.
