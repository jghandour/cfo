# A family trust's loss on its corporation's winding-up after its 21-year day, less the capital dividend past half the day's gain (s. 112(3.3))

Worked from the law before the engine ran (2026-12-03). ITA s. 54 "proceeds of disposition" (j), 83(2), 84(2), 104(4),
(6), (19), (24), 111(8), 112(3.3), read in src/test/resources/law/.

family-trust-winding-up-after-21-year-day's plan, but OpCo holds $40,100 of cash and opens with a $30,000 capital
dividend account: the trust (created June 30, 2006) holds all 100 of OpCo's common shares, their cost $100, their
paid-up capital $100; Alex, its only beneficiary, paid by `EQUAL`; OpCo closes on June 30, 2028.

## The 21-year day (June 30, 2027)

- s. 104(4)(b)(i), valued at the year end before: OpCo wound up then pays out its $40,100, all to the trust. The gain
  $40,000, the trust's own, on its 2027 T3; its cost after, $40,100.

## The winding-up (June 30, 2028)

- OpCo distributes its $40,100: $100 of paid-up capital returned (the trust's cash), a $40,000 dividend deemed (s.
  84(2)), $30,000 of it a capital dividend (its CDA, s. 83(2)), kept, and $10,000 non-eligible, paid to Alex.
- The shares are cancelled: proceeds $100 (s. 54 (j)), cost $40,100: a $40,000 loss before s. 112.
- s. 112(3.3), the shares acquired because of s. 104(4) on June 30, 2027, on what was received after that time: (a) the
  lesser of (i) the capital dividends, $30,000, and (ii) the loss less the taxable dividends, $40,000 − $10,000 =
  $30,000: $30,000, past (iii) half the lesser of (A) the loss, $40,000, and (B) the day's gain on them, $40,000:
  $20,000; so $10,000. (b) nil. The loss: $40,000 − $10,000 = $30,000.

## 2028 T3

- Income: the $10,000 non-eligible dividend, paid to Alex and deducted (s. 104(6)(b)).
- A $30,000 capital loss, a $15,000 allowable capital loss with no gain in the year: a net capital loss of $15,000,
  carried forward.

Not checked by hand: Alex's T1s and the 2027 T3's tax (the T3 calculator's).

The engine then ran and agreed with every figure above.

## The 2028 loss carried back (2026-12-05)

s. 111(1)(b), read in src/test/resources/law/: the 2028 net capital loss, $15,000, may be deducted in "the 3 taxation
years preceding" it. The trust filed 2026 and 2027 in the plan; 2026 had no taxable capital gain, 2027 the 21-year
day's, all its own. Carried back to 2027 (T3A), at the same one-half rate (s. 111(1.1)), line 35 takes all $15,000: none
is left to carry forward. The refund, 2027's tax as filed less its tax refiled with the loss, $5,433.95, comes with the
2028 balance (paid on March 31, 2029, after the plan); `lossCarryBack` shows both. The refiled 2027 tax is the T3
calculator's (its minimum tax on the gain is why the refund is less than 2027's tax): not checked by hand.
