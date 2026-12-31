# A family trust funded from an account, its beneficiary the owner's spouse, paid gains: s. 74.3(1)(a) and (b)

Worked from the law before the engine ran (2026-11-11). Alex and Sam (both born January 1, 1970, spouses since 2000,
both dying December 31, 2026). Alex holds a NON_REGISTERED account, $100,000 at a $100,000 adjusted cost base, returning
20% a year, of which 1% is interest and 2% capital gains distributed (the rest the units' price), reinvested. On January
1, 2026 Alex creates a family trust and gives it the account's holdings; its one beneficiary is Sam (Alex is none, so s.
75(2) doesn't reach the property). Its allocation pays Sam all its investments earn (SHARES). Inflation nil, Ontario.
ITA s. 12(1)(m), 69(1)(b)(ii), (c), 74.1(1), 74.2(1), 74.3(1), 74.5(5), (13), 104(6), (13), (21), 248(5), read in
src/test/resources/law/.

## The gift (January 1, 2026)

- At its value, $100,000, its cost $100,000 (s. 69(1)(b)(ii)): no gain. The trust's cost $100,000 (s. 69(1)(c)).
- Alex has transferred property to a trust in which Sam, a designated person in respect of Alex (s. 74.5(5)(a)), is
  beneficially interested, so s. 74.3(1) applies.

## 2026

- The holdings grow 20%, $20,000, with no flow before December 31: $1,000 of interest and $2,000 of capital gains
  distributed (each its yield of the year's growth, docs/model/projection.md: yield × ((1.2)^1 − 1) / 0.2 = the yield),
  reinvested: value $120,000, cost base $103,000. All $3,000 is income of the property (all the trust held); what it
  buys isn't the property (s. 248(5); the convention docs/model/trusts.md names), so the property is $117,000 /
  $120,000 = 0.975 of the holdings.
- December 31: the trust pays Sam its $1,000 of interest and designates to him its $2,000 of capital gains (s. 104(21)),
  $3,000 sold out of the holdings: the sale's gain $3,000 × ($120,000 − $103,000) / $120,000 = $425, 0.975 of it from
  the property ($414.375), kept by the trust (docs/model/trusts.md, Conventions).
- s. 74.3(1)(a): (i) what s. 12(1)(m) includes in Sam's income from the trust, $1,000 (the designated gains are out of
  it: s. 12(1)(m)(i)); (ii) the trust's income from the property before s. 104(6), $1,000 (no other designated person).
  The lesser, $1,000, is Sam's income from the property, Alex's by s. 74.1(1) (spouses all year, Alex resident, the
  payout on Alex's day of death, within the period).
- s. 74.3(1)(b): (i) the amount designated in respect of Sam, $2,000; (ii) the trust's taxable capital gains from its
  dispositions of the property over its allowable capital losses: the sale's $414.375 (before inclusion; one inclusion
  rate, so the lesser's taxable part is the taxable parts' lesser). A fund's capital gains distributed to the trust are
  no disposition by it of the property. The lesser, $414.375, is deemed Sam's taxable capital gain (its half, $207.19)
  from the disposition of the property, for s. 74.2: becoming his on December 31, in the attribution period, so (a)'s
  gain is Alex's (s. 74.2(1)(a)), and not Sam's (e).
- T3: interest $1,000, capital gains $2,425 (taxable $1,212.50); paid out and deducted (s. 104(6)) $1,000 and the
  $2,000's taxable $1,000; kept, the sale's $425, taxable $212.50, taxed in the trust. The slips (T4013: "Issue a T3
  slip reporting the income as that of the transferor"): Alex's, other income $1,000 and capital gains $414.38; Sam's,
  capital gains $1,585.63 (1,585.625).
- Alex's T1: other income $1,000, line 17600 $414.38. Sam's T1: line 17600 $1,585.63; the $3,000 comes into the
  household's cash.

Alex's and Sam's tax and the trust's are their calculators', not worked here.

2026-11-15, slips at the cent: the figure that moved, net income $792.81 to $792.82: the T3 slips' amounts are each at
the cent, their sum a cent above the cent-rounded sum of the unrounded. Each payer's slip is taken at the cent as the
payer reports it (HouseholdTax), so a figure that sums slips is the sum of their cents; no other figure moved by more
than a cent.
