# A spouse-funded account given a family trust, a minor paid past the owner's lesser: the funder's s. 74.3 on the rest

Worked from the law before the engine ran (2026-11-11). As family-trust-funded-from-account-spouse-funded, but Alex and
Sam die December 31, 2028, and the trust's only beneficiary is Casey, paid all of what its investments earn (SHARES, 1).
ITA s. 74.1(1), (2), 74.3(1)(a), 74.5(5), (9), 104(6), (13), 248(5), read in src/test/resources/law/.

## 2026 and the gift

- As there: Sam's $2,500 of the account's interest Sam's (s. 74.1(1)); at the gift Sam funded 10/21 of the $105,000.
  Alex transferred the holdings to a trust in which Casey, a designated person in respect of Alex (s. 74.5(5)(b)), is
  beneficially interested; Sam transferred 10/21 of them to it through Alex (s. 74.3(1), s. 74.5(9)), Casey a designated
  person in respect of Sam too.

## 2027

- $5,250 of interest, all from the property, reinvested at the year's end ($110,250). December 31 Casey is paid $5,250,
  sold out of the holdings at their cost (no gain), the property and what the income bought by their shares
  (docs/model/trusts.md): the property is $105,000 x 105,000 / 110,250 = $100,000 of the $105,000 left (s. 248(5): what
  the income buys isn't the property).
- Alex's transfer, Casey: (i) $5,250; (B) Casey's alone; (ii) $5,250. The lesser, all $5,250, Alex's by s. 74.1(2).
  Nothing is left Casey's for Sam's transfer ("and not of that person").

## 2028

- $5,250 of interest, $5,000 of it from the property (5% of $100,000). December 31 Casey is paid $5,250.
- Alex's transfer, Casey: (i) $5,250; (B) Casey's alone; (ii) $5,000. The lesser, $5,000, Alex's by s. 74.1(2); $250 is
  still Casey's income.
- Sam's transfer, Casey: (i) $5,250 (what s. 12(1)(m) included); (B) Casey's alone (Alex is paid nothing); (ii) 10/21 of
  $5,000, $2,380.95. The lesser, $2,380.95, is Casey's income from Sam's property, Sam's by s. 74.1(2) (Casey 13, Sam
  resident), but only what's still Casey's can be: s. 74.1(2) deems it the individual's "and not of that person", and
  $5,000 of it already isn't Casey's. No provision orders the two transfers; the owner's first is the convention
  (docs/model/trusts.md, Conventions). So $250 is Sam's.
- T3 each year: other income $5,250, all paid and deducted (s. 104(6)), tax nil. Slips (T4013, in the transferor's
  name): 2027 Alex's $5,250; 2028 Alex's $5,000 and Sam's $250; none for Casey. Casey's $5,250 leaves the plan each year
  (warned TRUST_DEPENDANT_ALLOCATION).

Alex's and Sam's tax are the personal tax calculator's, not worked here.

The engine agreed with every figure above.
