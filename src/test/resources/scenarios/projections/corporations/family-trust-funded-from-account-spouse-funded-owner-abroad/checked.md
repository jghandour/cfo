# A family trust funded from an account a spouse funded part of, its owner abroad: the funder's own s. 74.3(1) on a minor

Worked from the law before the engine ran (2026-11-11). As family-trust-funded-from-account-spouse-funded, but the
trust's only beneficiary is Casey (Alex no beneficiary, so s. 75(2) doesn't reach the property), paid all, and Alex
ceases to reside in Canada on July 1, 2027. Alex and Sam (both born January 1, 1970, spouses since 2000, both dying
December 31, 2027); Casey, their child, born January 1, 2015, a dependant. Alex's NON_REGISTERED account, $50,000 at a
$50,000 cost base, earns 5% a year, all interest, reinvested; on January 1, 2026 Sam gives Alex $50,000 for it; on
January 1, 2027 Alex creates the trust and gives it the account's holdings. Inflation nil, Ontario. ITA s. 69(1)(b)(ii),
(c), 74.1(1), (2), 74.3(1)(a), 74.5(5), 104(6), (13), read in src/test/resources/law/.

## 2026

- As family-trust-funded-from-account-spouse-funded's: $5,000 of interest, Sam's half $2,500 Sam's (s. 74.1(1)), Alex's
  own $2,500 Alex's; at the year's end Sam funded $50,000 of the $105,000: 10/21.

## The gift (January 1, 2027)

- At its value, $105,000, its cost $105,000 (s. 69(1)(b)(ii)): no gain. The trust's cost $105,000 (s. 69(1)(c)).
- Alex transferred property to a trust in which Casey, a designated person in respect of Alex (s. 74.5(5)(b)), is
  beneficially interested: s. 74.3(1)(a) for Alex's transfer, for s. 74.1(2). And Sam transferred property (10/21 of the
  holdings) to the trust "indirectly ... by any other means whatever" (through Alex), in which Casey, a designated
  person in respect of Sam too (under 18, Sam's child), is beneficially interested: s. 74.3(1)(a) for Sam's.

## 2027

- The holdings earn 5% of $105,000: $5,250 of interest, all income from the property, all paid to Casey on December 31
  (s. 104(6), (13)).
- Alex's transfer: s. 74.1(2) attributes the minor's income "during the period throughout which the individual is
  resident in Canada". Alex ceased to reside on July 1; the trust's income is Casey's for its year, payable at its end
  (the plan dates a trust's payouts on December 31), after Alex left: none of it is Alex's. So none reaches Sam through
  Alex (s. 74.1(1) on Alex's income from Sam's property: Alex has none).
- Sam's transfer, Casey: (i) $5,250; (B) $5,250 (Casey alone is a beneficiary designated in respect of Sam); (ii) the
  trust's income from Sam's property, 10/21 of $5,250 = $2,500, times 5,250 / 5,250: $2,500. The lesser, $2,500, is
  Casey's income from Sam's property, Sam's by s. 74.1(2) (Sam resident all year, Casey 12 at its end).
- So Sam has $2,500 of other income from the trust, on a T3 slip in Sam's name (T4013: "reporting the income as that of
  the transferor"); Casey $2,750, leaving the plan (warned TRUST_DEPENDANT_ALLOCATION); Alex nothing. T3: other income
  $5,250, all paid out and deducted (s. 104(6)), tax nil. Before the fix Casey had all $5,250 and Sam none.

Alex's and Sam's tax are the personal tax calculator's, not worked here.
