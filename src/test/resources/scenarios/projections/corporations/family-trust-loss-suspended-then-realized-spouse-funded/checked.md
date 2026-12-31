# A spouse-funded family trust's loss suspended, then realized: s. 75(2), then s. 74.2(1)(b) on the released loss

Worked from the law before the engine ran (2026-11-14). family-trust-loss-suspended-then-realized with Sam (born January
1, 1955, dies December 31, 2028), Alex's spouse since 2000, who on January 1, 2026, before the gift, gives Alex $20,000
from Sam's chequing for his NON_REGISTERED account. Alex (born January 1, 1955, dies December 31, 2028) then, the same
day, creates the family trust, its only beneficiary himself (a capital interest, the default: s. 75(2)(a)(i); paid all
its investments earn, EQUAL), and gives it the account's holdings. On January 10, 2027 he buys $10,000 of XEQT into his
second account from his chequing, and on June 30, 2027 sells all of it. Inflation nil, Ontario. ITA s. 12(1)(m),
40(2)(g)(i), (3.3), (3.4), 53(1)(f), 54 "superficial loss", 69(1)(b)(ii), (c), 74.1(1), 74.2(1), 74.3(1), 74.5(5),
75(2), 104(13), 248(5), 251.1(1)(g)(i), (3), (4)(d)(i), read in src/test/resources/law/.

As the base's, a family trust's deed is discretionary, so it has no alter ego trust's terms (docs/model/trusts.md,
Conventions): the gift is at value.

## Sam's funding and the gift (January 1, 2026)

- Sam's $20,000 is property Sam transferred to Alex, a spouse (s. 74.1(1), 74.2(1)); deposited, it buys the account's
  holdings by value (docs/model/projection.md): $10,000 of the bond fund and $10,000 of XEQT, property substituted for
  it (s. 248(5)). The account: the bond fund $110,000 at a $110,000 cost, XEQT $110,000 at a $160,000 cost (s. 47(1)),
  1/11 of it what Sam funded. Alex holds it for none of the year: no income for s. 74.1(1) to reach.
- The gift at value (s. 69(1)(b)(ii)): the bond fund no gain; XEQT $110,000 for a $160,000 cost, a $50,000 loss,
  superficial (the trust, affiliated with Alex, s. 251.1(1)(g)(i), (4)(d)(i), acquires the units and owns them on
  January 31: s. 54), nil (s. 40(2)(g)(i)), so no loss for s. 74.2(1) on the part Sam funded either. The trust's cost:
  XEQT $110,000 (s. 69(1)(c)) + $50,000 (s. 53(1)(f)) = $160,000, the bond fund $110,000.

## 2026

- The bond fund's interest, $5,500, reinvested (value and cost $115,500), all from the property Alex transferred: Alex's
  (s. 75(2)), on a slip in his name (T4013). The property's share of the investments falls to 220,000 / 225,500 = 40/41
  (what the interest buys isn't the property, s. 248(5), the convention in docs/model/trusts.md).
- Sam's transfer reaches the trust through s. 74.3(1) (Alex a designated person in respect of Sam, beneficially
  interested in a trust holding property substituted for what Sam transferred): for s. 74.1 Alex's income "from the lent
  or transferred property" is the lesser of (i), what s. 12(1)(m) includes of Alex's payouts (nil: all of it s. 75(2)'s)
  and (ii), the trust's income from the property (nil: s. 75(2) made it Alex's). None of it is Sam's, as in
  family-trust-funded-from-account-spouse-funded-loss.
- December 31: the $5,500 paid to Alex, sold pro rata: XEQT $2,682.93 (110,000 / 225,500 of it, 1/41 of its units), the
  bond fund $2,817.07 (no gain). The XEQT sale's loss: $2,682.93 - $160,000 / 41 = -$1,219.51. Alex's January 10, 2027
  purchase makes all of it nil (s. 40(3.4)(a)), suspended, as the base's. T3: other income $5,500, all allocated to
  Alex; tax nil.

## 2027

- June 30: Alex sells his XEQT (no gain); the 30-day period from just after it releases the suspended $1,219.51, the
  trust's loss then (s. 40(3.4)(b)(i)). s. 75(2): the property's share that day, 40/41, Alex's, $1,189.77; the trust's
  own $29.74.
- The bond fund ($112,682.93 at the year's start) earns $5,634.15: 40/41 of it the property's, $5,496.73, Alex's (s.
  75(2)), $137.42 the trust's own, paid to Alex. s. 74.3(1)(a): (i), what s. 12(1)(m) includes of Alex's payouts, is the
  $137.42; (ii), the trust's income from the property, nil (the $137.42 is what the reinvested interest earned, not the
  property's; the property's own s. 75(2)'s). The lesser nil: none of it is Sam's.
- December 31's sale for the payout: XEQT $2,679.74 of $107,317.07, cost $3,897.80 of $156,097.56, a $1,218.06 loss (no
  one acquires XEQT in the 30 days either side); the property's share after the reinvestment, 40/41 x 220,000 /
  225,634.15 = 0.951249: Alex's $1,158.68 (s. 75(2)), the trust's $59.38.
- s. 74.2(1): Alex's allowable capital losses from dispositions of property substituted for what Sam transferred: s.
  75(2) makes the losses from the property's disposition his, and s. 74.2(1)(a) asks of dispositions of the property,
  not who disposed of it (the reading in family-trust-funded-from-account-spouse-funded-loss). Sam funded 1/11 of the
  property (the units are identical, pooled, so each sale takes Sam's units by their share): of Alex's $2,348.45 of s.
  75(2) losses, $213.50 (213.4953) is Sam's (s. 74.2(1)(b): the losses exceed the gains; spouses all year, Sam
  resident), Alex's $2,134.95 (2,134.9525). No gain of Alex's on Sam's property offsets it.
- T3: other income $5,634.15, allocated to Alex on two slips ($5,496.73 marked deemedIncomeOfThePerson, $137.42 not);
  the contributors' losses on slips of their own, box 21 in brackets (T4013), each marked deemedIncomeOfThePerson:
  Alex's $2,134.95, Sam's $213.50; the trust's own $29.74 + $59.38 = $89.12 of capital loss, a $44.56 net capital loss
  carried forward. Tax nil. Investments at the year's end $220,000.

The tax on Alex's and Sam's returns is the personal tax calculator's, not worked here; 2028 (their deaths) isn't worked.

The engine agreed with every figure above (Sam's $20,000 in the account before the gift: the trust's 2026 interest
$5,500).

2026-11-15, slips at the cent: the figure that moved, net capital loss deduction $1,579.47 to $1,579.48: the trust's
capital gain on Schedule 3's line 17600 is taken at the cent (half up) before the loss is applied to it. Each payer's
slip is taken at the cent as the payer reports it (HouseholdTax), so a figure that sums slips is the sum of their cents;
no other figure moved by more than a cent.

2026-11-15, a trust's payouts at the cent: the figures that moved, 2027's payout $5,634.15 to $5,634.14 (the household's
cash and estate a cent less from then, the trust's investments $220,000.00 to $220,000.01), 2028's slip of the trust's
own income to Alex $281.21 to $281.20 and Alex's 2028 capital loss from the trust $1,024.00 to $1,023.99 (net capital
loss deduction $1,579.48 to $1,579.47). The holdings' interest is $5,634.146341 in 2027 and $5,768.133341 in 2028, paid
with every digit; each is now paid to the cent, rounded down so no payout passes the income (s. 104(6)(b)): $5,634.14
and $5,768.13, the fractions kept, the year end's sales and the losses on them that much different.
