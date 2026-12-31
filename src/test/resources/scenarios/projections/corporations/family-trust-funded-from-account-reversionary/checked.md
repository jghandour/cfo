# A family trust funded from its contributor's account, the contributor a capital beneficiary: s. 75(2)

Worked from the law before the engine ran (2026-11-11). Alex (born January 1, 1955, dies December 31, 2027) holds a
NON_REGISTERED account, $100,000 at a $100,000 adjusted cost base, earning 5% a year, all of it interest, reinvested. On
January 1, 2026 Alex creates a family trust and gives it the account's holdings; its beneficiaries are Alex (a capital
interest, the default) and Sam (born 2000, a dependant, an adult: no designated person in respect of Alex, s. 74.5(5)).
Its allocation pays Sam half of what its investments earn (SHARES), the rest kept. Inflation nil, Ontario. ITA s.
69(1)(b)(ii), (c), 75(2), 104(6), (13), 248(5), Taxation Act, 2007 s. 7.1(1), read in src/test/resources/law/.

## The gift (January 1, 2026)

- At its value, $100,000, its cost $100,000 (s. 69(1)(b)(ii)): no gain. The trust's cost $100,000 (s. 69(1)(c)).
- Alex is a capital beneficiary, so the trust holds the property on condition that it may revert to Alex (s.
  75(2)(a)(i)): its income, and its taxable capital gains, are Alex's while Alex exists and is resident in Canada (all
  of the plan).

## 2026

- The holdings earn $5,000 of interest, reinvested: value and cost base $105,000. All of it is income from the property
  (the property is all the trust holds until then).
- The allocation pays Sam $2,500 on December 31, sold out of the holdings at cost (no gain): $102,500. The trust keeps
  $2,500.
- s. 75(2): all $5,000 is Alex's income. The trust reports it and issues a T3 slip in Alex's name (T4013): Alex's slip
  other income $5,000 (box 26); Sam's slip nil. The T3's taxable income nil, its tax nil.
- Alex's T1: other income (line 13000) $5,000; no money comes to the household (Sam's $2,500 leaves the plan with Sam, a
  dependant, warned TRUST_DEPENDANT_ALLOCATION $2,500; the rest stays in the trust).
- The $5,000 reinvested is the trust's income, not the property (what it buys isn't the property or property substituted
  for it, s. 248(5)): of the $105,000, the property is $100,000, 20/21. The sale for Sam's payout takes the property and
  the rest by those shares (a convention, as an account's funders'), so after it the property is still 20/21 of
  $102,500.

## 2027

- The holdings earn 5% of $102,500: $5,125 of interest, reinvested ($107,625). The property's part: 20/21 x $5,125 =
  $4,880.95 (4,880.952380...).

- Sam is paid half, $2,562.50: of it 20/21, $2,440.48, Alex's income (s. 75(2)); $122.02 (122.023809...) Sam's (s.
  104(13)), deducted (s. 104(6)). The trust keeps $2,562.50: its 20/21, $2,440.48, Alex's income; $122.02 kept, the
  trust's own.

- T3: other income $5,125, allocated $4,880.95 to Alex and $122.02 to Sam; taxable income $122.02 (122.023809...), taxed
  at the top rate: federal 33% $40.27, Ontario 20.53% $25.05 (Taxation Act, 2007 s. 7.1(1), the "top marginal tax
  rate"), no minimum tax (20.5% of $122.02, $25.01, under the regular federal tax): $65.32, paid on its balance-due day
  in 2028, after the plan.

- Alex's T1: other income (line 13000) $4,880.95, no money with it; under the basic personal amount.

- The trust's investments at the end of 2027: $107,625 less Sam's $2,562.50, $105,062.50.

- The household's cash: nothing from the trust; in 2027 the sales tax credits on 2026's income, $411.50 (their own
  calculator's, not worked here).

Alex's tax is the personal tax calculator's, not worked here.

The engine agreed with every figure above but one, the hand check's own error: worked first as Ontario's 13.16% with its
surtax ($16.06, $56.33 in all), where s. 7.1(1) taxes a trust at 20.53%; the engine's $25.05 is the statute's. The
allocations' total on the T3 is $5,002.98, its two slips' unrounded amounts summed.
