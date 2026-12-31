# A spouse-funded account given a family trust, the funder a beneficiary, paid gains: s. 74.3(1)(a), (b) both ways, once

Worked from the law before the engine ran (2026-11-11). Alex and Sam (both born January 1, 1970, spouses since 2000,
both dying December 31, 2027). Alex holds a NON_REGISTERED account, $50,000 at a $54,000 cost base, returning 10% a
year, of which 2% is interest and 4% capital gains distributed (the rest the units' price), reinvested; on January 1,
2026 Sam gives Alex $50,000 for it. On January 1, 2027 Alex creates a family trust and gives it the account's holdings;
its beneficiaries are Alex and Sam, neither with an interest in its capital (so s. 75(2)(a)(i) reaches neither: the
property can't revert to the person it was received from), paid half each of what its investments earn (SHARES).
Inflation nil, Ontario. ITA s. 12(1)(m), 38, 69(1)(b)(ii), (c), 74.1(1), 74.2(1), 74.3(1), 74.5(5), 104(6), (13), (21),
248(5), read in src/test/resources/law/. The plan grows the holdings by the year's return, a yield's part of it its
yield over the year (docs/model/projection.md), reinvested at the year's end.

## 2026

- Sam's $50,000 is property Sam transferred to Alex: half the account's units from January 1 ($100,000, cost base
  $104,000). The year: $2,000 of interest and $4,000 of gains distributed, and $4,000 of price; half of each
  distribution is Alex's income from Sam's property, Sam's (s. 74.1(1); a fund's designated gains are income from the
  units, docs/model/spousal-attribution.md): $1,000 and $2,000. Reinvested: value $110,000, cost base $110,000. Before
  the reinvestment Sam's half is $52,000 of $104,000; the reinvestment is Alex's own
  (docs/model/spousal-attribution.md), so Sam funded $52,000 / $110,000 = 26/55 at the year's end.

## The gift (January 1, 2027)

- At its value, $110,000, its cost $110,000 (s. 69(1)(b)(ii)): no gain. The trust's cost $110,000 (s. 69(1)(c)).
- Alex transferred property to a trust in which Sam, a designated person in respect of Alex (s. 74.5(5)(a)), is
  beneficially interested: s. 74.3(1) for Alex's transfer, all the holdings. And Sam transferred 26/55 of them to the
  trust through Alex ("indirectly ... by any other means whatever"), in which Alex, a designated person in respect of
  Sam, is beneficially interested: s. 74.3(1) for Sam's (docs/model/trusts.md, Readings). Sam is no designated person in
  respect of himself.

## 2027

- The holdings earn $2,200 of interest and $4,400 of gains distributed, all from the property, and $4,400 of price:
  value $121,000, cost base $116,600. What the income buys isn't the property (s. 248(5)): it is $114,400 / $121,000 of
  the holdings.
- December 31: Alex and Sam are each paid $1,100 of interest and designated $2,200 of the gains (s. 104(21)), $6,600
  sold out of the holdings: cost $6,600 x 116,600 / 121,000 = $6,360, a $240 gain, the property's $226.91
  (226.909090...), kept by the trust (docs/model/trusts.md, Conventions).
- Alex's transfer, Sam's payout. (a): (i) $1,100 (the designated gains out of it, s. 12(1)(m)(i)); (B) Sam's alone; (ii)
  the trust's income from the property, $2,200 of interest and the gains' taxable half, $2,200: $4,400. The lesser,
  $1,100, Sam's income from Alex's property, Alex's (s. 74.1(1)). (b): (i) $2,200; (ii) the trust's gains from disposing
  of the property, $226.91: deemed Sam's gain from disposing of the property, Alex's (s. 74.2(1)(a)).
- That $1,100 and $226.91 aren't Alex's income and gain from the property Sam transferred to Alex, so nothing of them is
  Sam's again. The interest: Sam's transfer reaches the trust through s. 74.3(1) (s. 74.5(9)), which fixes, for s. 74.1,
  "the income of the designated person [Alex] ... from the lent or transferred property" as its lesser (below); nothing
  else of Alex's is income from that property for s. 74.1. The gain: s. 74.2(1)(a) needs the recipient's taxable capital
  gains "from dispositions of property ... that is lent or transferred property or property substituted therefor"; the
  gain s. 74.2(1)(a) deems Alex's for Alex's transfer is "from the disposition of property other than listed personal
  property", no property named. Re-checked 2026-11-11: an earlier check gave $520 and $107.27 of them to Sam again (s.
  74.1(1), s. 74.2(1)(a)), the return step removed.
- Sam's transfer, Alex's payout. (a): (i) $1,100; (B) Alex's alone; (ii) 26/55 of $4,400, $2,080: the lesser, $1,100,
  Alex's income from Sam's property, Sam's. (b): (i) $2,200; (ii) 26/55 of $226.91, $107.27: deemed Alex's gain from
  disposing of Sam's property, Sam's (s. 74.2(1)(a)).
- So: interest Alex $1,100, Sam $1,100; capital gains Alex $2,200 - $107.27 + $226.91 = $2,319.64, Sam $2,200 -
  $226.91 + $107.27 = $2,080.36 (of $4,400). Slips in each one's name (T4013): Alex's other income $1,100, capital gains
  $2,319.64; Sam's other income $1,100, capital gains $2,080.36. Each gets $3,300 of cash.
- T3: other income $2,200 and taxable capital gains $2,200 designated, paid and deducted (s. 104(6)); its own $240 gain
  kept, $120 taxable at the top rate: federal 33% $39.60 and Ontario 20.53% $24.64, due after the plan. Investments at
  the year's end $121,000 - $6,600 = $114,400. The engine's T3 adds minimum tax (a trust other than a qualified
  disability trust has no exemption, s. 127.51 C (b); its adjusted taxable income the whole $240 gain): $77.53 in all,
  the estate income tax calculator's, not worked here (noted after the engine ran; the $64.24 above was the regular tax
  alone). The heirs' figures count $114,400 - $77.53 = $114,322.47.

Alex's and Sam's tax are the personal tax calculator's, not worked here.

The engine agreed with every attribution figure above.
