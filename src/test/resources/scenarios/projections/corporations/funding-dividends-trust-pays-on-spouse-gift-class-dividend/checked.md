# s. 74.3 weighs the year: a class dividend and the funding's together

Worked from the law before the engine ran (2026-11-11), the household's tax excepted (the personal tax calculator's,
read from the engine after and checked against the method). funding-dividends-trust-pays-on-spouse-gift's plan, with two
changes: the trust also holds all 100 common shares of OpCo (no business, $20,000 of cash), bought with a second $100
gift from Alex on January 1, 2026, and OpCo declares it a $10,000 non-eligible dividend on July 1, 2026; and its
allocation pays Sam 75% of what it receives (SHARES), the rest kept. ITA s. 12(1)(m), 74.1(1), 74.3(1)(a), 74.5(5),
(13), 104(6), (13), (19), (24), read in src/test/resources/law/.

## The trust's year

- OpCo's $10,000 (July 1): Sam is paid $7,500, the trust keeps $2,500.
- HoldCo's funding dividend: of the trust's half, the capital part kept (s. 83(2)), the non-eligible part F paid 75% to
  Sam (0.75F), the rest kept.
- s. 75(2) doesn't apply (Alex no beneficiary, no say).

## s. 74.3(1)(a), on the year's totals

- (i) what s. 12(1)(m) includes in Sam's income from the trust for the year: $7,500 + 0.75F (not split income: no
  related business).
- (ii) the trust's income for the year from the property or property substituted for it, before s. 104(6): all of OpCo's
  dividend (its shares bought with Alex's gift alone), $10,000, and half of HoldCo's non-eligible part (its shares half
  Alex's gift, half the other), 0.5F: $10,000 + 0.5F, times Sam's share of the designated persons' (i), the whole.
- Sam's income from the property is the lesser, s. 74.1(1) making it Alex's and not Sam's (spouses all year, Alex
  resident): $7,500 + 0.75F where F <= $10,000, else $10,000 + 0.5F.
- Not a dividend at a time: weighed dividend by dividend it would be $7,500 (OpCo: the lesser of $7,500 and $10,000)
  plus 0.5F (HoldCo: of 0.75F and 0.5F), less than the year's lesser by min(0.25F, $2,500). Each payout's part is the
  lesser's share of Sam's payouts of its type (all non-eligible: one share): (lesser) / ($7,500 + 0.75F).

## The funding

The household counts what Sam is paid of the funding dividend as it's drawn, and OpCo's payout on July 1 among the
year's cash. HoldCo's dividend D (the $10,000 CDA first, half each) gives the household Alex's D/2 and Sam's 0.75 of the
trust's non-eligible half, F = (D - $10,000)/2.

## Read after the engine ran

The engine drew one dividend on January 1, D = $50,000: the household's $40,000 is Alex's $25,000 and Sam's 0.75F, F =
($50,000 - $10,000)/2 = $20,000, 0.75F = $15,000 (OpCo's July payout comes after the January need; the tax of the deaths
is the estate's, as in the base scenario). Checked against the method:
- F = $20,000 > $10,000, so Sam's income from the property is $10,000 + 0.5F = $20,000 (of (i) $7,500 + $15,000 =
  $22,500): Alex's. Sam keeps $2,500. Dividend by dividend it would have been $17,500.
- The trust's T3: actual dividends $30,000 (OpCo $10,000, HoldCo's non-eligible $20,000; the $5,000 capital kept),
  $22,500 allocated (Sam's payouts), its slips Alex's $20,000.00 (taxable $23,000.00) and Sam's $2,500.00 ($2,875.00);
  it keeps $7,500, net income $8,625 with the gross-up, taxed in the trust at the top rate.
- The T1s: Alex's non-eligible dividends $20,000 (HoldCo's half, less its $5,000 capital) + $20,000 (s. 74.1(1)) =
  $40,000; Sam's $2,500.
- HoldCo: withdrawals $50,000; OpCo $10,000.

The engine agreed with the method; its figures are the ones above.
