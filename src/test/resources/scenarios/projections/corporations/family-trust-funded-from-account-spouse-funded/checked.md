# A family trust funded from an account a spouse funded part of: s. 74.3(1) and s. 74.1(1) carried into the trust

Worked from the law before the engine ran (2026-11-11). Alex and Sam (both born January 1, 1970, spouses since 2000,
both dying December 31, 2027); Casey, their child, born January 1, 2015, a dependant. Alex holds a NON_REGISTERED
account, $50,000 at a $50,000 cost base, earning 5% a year, all interest, reinvested; on January 1, 2026 Sam gives Alex
$50,000 for it. On January 1, 2027 Alex creates a family trust and gives it the account's holdings; its beneficiaries
are Alex, with no interest in its capital (so s. 75(2)(a)(i) doesn't reach the property, nor (a)(ii) or (b)), and Casey,
paid half each of what its investments earn. Inflation nil, Ontario. ITA s. 69(1)(b)(ii), (c), 74.1(1), (2), 74.3(1)(a),
74.5(5), 104(6), (13), 248(5), read in src/test/resources/law/.

## 2026

- Sam's $50,000 is property Sam transferred to Alex, Sam's spouse: half the account, $100,000, from January 1. Its 5%,
  $5,000 of interest, reinvested: Sam's half, $2,500, is Alex's income from property Sam transferred, so Sam's (s.
  74.1(1)); Alex's own $2,500 Alex's. The interest reinvested is the owner's own (income on it isn't income from Sam's
  property; docs/model/spousal-attribution.md), so at the year's end Sam funded $50,000 of the $105,000: 10/21.

## The gift (January 1, 2027)

- At its value, $105,000, its cost $105,000 (s. 69(1)(b)(ii)): no gain. The trust's cost $105,000 (s. 69(1)(c)).
- Alex transferred property to a trust in which Casey, a designated person in respect of Alex (s. 74.5(5)(b)), is
  beneficially interested: s. 74.3(1)(a) for Alex's transfer. And Sam transferred property (10/21 of the holdings) to a
  trust "indirectly ... by any other means whatever" (through Alex), in which Alex, a designated person in respect of
  Sam (s. 74.5(5)(a)), is beneficially interested: s. 74.3(1)(a) for Sam's (docs/model/trusts.md, Readings).

## 2027

- The holdings earn 5% of $105,000: $5,250 of interest, all income from the property. December 31: Alex is paid $2,625,
  Casey $2,625.
- Alex's transfer, Casey: (i) $2,625; (B) $2,625 (Casey alone is designated in respect of Alex); (ii) $5,250. The
  lesser, $2,625, is Casey's income from Alex's property, Alex's by s. 74.1(2) (Casey 12, Alex resident).
- That $2,625 isn't Alex's income from the property Sam transferred to Alex, for s. 74.1: Sam's transfer reaches the
  trust through s. 74.3(1) (s. 74.5(9)), which fixes, for s. 74.1, the income of each designated person in respect of
  Sam from it as its lesser (Alex's below). Casey's $2,625, all Alex's by s. 74.1(2) for Alex's transfer, is "not of
  that person": nothing of it is left Casey's for Sam's (docs/model/trusts.md, Conventions: the owner's first).
  Re-checked 2026-11-11: an earlier check gave $1,250 of it to Sam again by s. 74.1(1), the return step removed.
- Sam's transfer, Alex: (i) Alex's $2,625; (B) $5,250 (Alex and Casey, each designated in respect of Sam throughout the
  year: Alex the spouse, Casey under 18); (ii) the trust's income from Sam's property, 10/21 of $5,250 = $2,500, times
  2,625 / 5,250: $1,250. The lesser, $1,250, is Alex's income from Sam's property, Sam's by s. 74.1(1).
- So Sam has $1,250, Alex $4,000, Casey nothing. T3: other income $5,250, all paid out and deducted (s. 104(6)), tax
  nil. Slips in each one's name (T4013: "reporting the income as that of the transferor"): Alex's $4,000, Sam's $1,250;
  none for Casey.
- Alex's T1: other income $4,000; Sam's $1,250. Alex's $2,625 comes into the household's cash; Casey's $2,625 leaves the
  plan (warned TRUST_DEPENDANT_ALLOCATION).

Alex's and Sam's tax are the personal tax calculator's, not worked here.
