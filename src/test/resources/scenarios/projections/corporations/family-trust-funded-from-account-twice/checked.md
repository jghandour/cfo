# A family trust given an account's holdings twice: each transfer's share of the investments kept apart

Worked from the law before the engine ran (2026-11-11). Alex (born January 1, 1955, dies December 31, 2027) holds a
NON_REGISTERED account, $150,000 at a $150,000 adjusted cost base, earning 5% a year, all of it interest, reinvested. On
January 1, 2026 Alex creates a family trust and gives it $100,000 of the account; on January 1, 2027, $50,000 more. Its
beneficiaries are Alex (a capital interest, the default) and Sam (born 2000, a dependant, an adult: no designated person
in respect of Alex, s. 74.5(5)). Its allocation pays Sam half of what its investments earn (SHARES), the rest kept.
Inflation nil, Ontario. ITA s. 69(1)(b)(ii), (c), 75(2), 104(6), (13), 248(5), Taxation Act, 2007 s. 7.1(1), read in
src/test/resources/law/.

## The gifts

- Each at its value, its cost that value (the account's reinvested interest adds to its cost base): no gain (s.
  69(1)(b)(ii)); the trust's cost the value (s. 69(1)(c)). Alex is a capital beneficiary, so the trust holds each on
  condition that it may revert to Alex (s. 75(2)(a)(i)): the income from each, and from property substituted for it, is
  Alex's while Alex exists and is resident in Canada (all of the plan).

## 2026

- The trust's investments are the first gift, $100,000: they earn $5,000 of interest, reinvested ($105,000), all of it
  income from the property, Alex's (s. 75(2)).
- Sam is paid $2,500 on December 31, sold at cost ($102,500): Alex's income, its money Sam's (leaving the plan with Sam,
  a dependant: TRUST_DEPENDANT_ALLOCATION). The $2,500 kept is Alex's income too. T3: $5,000 allocated to Alex, taxable
  income nil.
- The $5,000 reinvested isn't the property (s. 248(5)): of the $105,000 the first gift is $100,000, 20/21, and still
  20/21 of the $102,500 after the payout's sale (by shares, a convention): $97,619.05 (97,619.047...).
- The account, $50,000 left, earns $2,500 of interest, Alex's own, reinvested: $52,500, its cost $52,500.

## The second gift (January 1, 2027)

- $50,000 of the account, at its cost: no gain. The trust's investments $152,500, of which the first gift's property
  $97,619.05, the second's $50,000 (the trust's 2026 interest is in neither, so the second isn't diluted by it), the
  rest the trust's own, $4,880.95: the property is $147,619.05 of $152,500 (0.967993...).

## 2027

- The investments earn $7,625 of interest, reinvested ($160,125): the property's part $7,380.95 (7,380.952...), Alex's
  (s. 75(2)); the trust's own $244.05.
- Sam is paid half, $3,812.50: of it the property's share, $3,690.48 (3,690.476...), Alex's income; $122.02 (122.023...)
  Sam's, deducted (s. 104(6)). The trust keeps $3,812.50: $3,690.48 Alex's, $122.02 the trust's own.
- T3: other income $7,625, allocated $7,380.95 to Alex and $122.02 to Sam; taxable income $122.02, at the top rate:
  federal 33% $40.27, Ontario 20.53% $25.05: $65.32, paid in 2028, after the plan.
- Alex's T1: other income (line 13000) $7,380.95, no money with it.
- The trust's investments at the end of 2027: $160,125 less Sam's $3,812.50, $156,312.50.

Alex's tax is the personal tax calculator's, not worked here.

The engine agreed with every figure above.
