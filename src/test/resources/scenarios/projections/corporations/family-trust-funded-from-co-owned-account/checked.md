# A family trust funded from a co-owned account: each co-owner's share their own transfer

Worked from the law before the engine ran (2026-11-11). Alex and Jordan (both born January 1, 1955, both die December
31, 2027; not spouses) hold a NON_REGISTERED account half each (`ownerShare` 0.5): $100,000 at a $60,000 adjusted cost
base, each one's half $50,000 at $30,000, earning 5% a year, all of it interest, reinvested. On January 1, 2026 a family
trust is created and given the account's holdings; its beneficiaries are Alex (a capital interest, the default) and Sam
(born 2000, a dependant, an adult: no designated person in respect of either, s. 74.5(5)). Jordan is no beneficiary. Its
allocation pays Sam half of what its investments earn (SHARES), the rest kept. Inflation nil, Ontario. ITA s.
69(1)(b)(ii), (c), 75(2), 104(6), (13), 248(5), Taxation Act, 2007 s. 7.1(1), read in src/test/resources/law/.

## The gifts (January 1, 2026)

- Each co-owner disposes of their own half: each is a taxpayer who "has disposed of anything ... to any person by way of
  gift inter vivos" (s. 69(1)(b)(ii)), deemed to receive its fair market value, $50,000, at a $30,000 cost: a $20,000
  capital gain on each one's 2026 return. The trust acquires each half at $50,000 (s. 69(1)(c)): its cost $100,000.
- Alex is a capital beneficiary, so the trust holds the half it "received" from Alex on condition that it may revert to
  Alex (s. 75(2)(a)(i)): its income and taxable capital gains are Alex's while Alex exists and is resident in Canada
  (all of the plan). Jordan's half can't revert to Jordan, who is no beneficiary: s. 75(2) doesn't reach it, so its
  income is the trust's.

## 2026

- The holdings earn $5,000 of interest, reinvested: value and cost base $105,000. Half of it, $2,500, is from Alex's
  property (Alex's by s. 75(2)); $2,500 from Jordan's (the trust's).
- The allocation pays Sam $2,500 on December 31, sold out of the holdings at cost (no gain): $102,500. Of the payout,
  Alex's property's half, $1,250, is Alex's income (s. 75(2)); $1,250 is Sam's (s. 104(13)), deducted (s. 104(6)). Of
  the $2,500 kept, $1,250 is Alex's income no money comes with; $1,250 the trust's own.
- T3: other income $5,000, allocated $2,500 to Alex (s. 75(2)'s slip in Alex's name) and $1,250 to Sam; taxable income
  $1,250, at the top rate: federal 33% $412.50, Ontario 20.53% $256.63 (256.625), no minimum tax (20.5% of $1,250,
  $256.25, under the regular federal tax): $669.13, paid on its balance-due day in 2027.
- Alex's T1: other income (line 13000) $2,500, no money with it, and the $20,000 gain; Jordan's T1: the $20,000 gain.
  Sam's $2,500 leaves the plan with Sam, a dependant (TRUST_DEPENDANT_ALLOCATION).
- The $5,000 reinvested is the trust's income, not the property (s. 248(5)): of the $105,000, Alex's half is $50,000,
  10/21, Jordan's 10/21, the rest 1/21. The sale for Sam's payout takes them by those shares (a convention, as an
  account's funders'), so after it Alex's property is still 10/21 of $102,500.

## 2027

- The trust pays its 2026 tax, $669.13, on March 31, 2027, sold out of its holdings at cost (no gain) by shares, so
  Alex's property is 10/21 of what's left until the holdings grow again.
- The holdings earn $5,099.85 of interest, reinvested (the plan's growth compounds over the days: $1,226.76 on $102,500
  to March 31, $3,873.09 on $103,057.63 after the tax). Alex's property's part: 10/21 of the first, $584.17, and of the
  second its share then, 10/21 x $102,500 / $103,726.76, $1,822.52: $2,406.69.
- Sam is paid half, $2,549.93 (2,549.925): of it Alex's property's share of the year's interest (2,406.69 / 5,099.85),
  $1,203.34, Alex's income (s. 75(2)); $1,346.58 Sam's, deducted. Of the $2,549.93 kept, $1,203.35 is Alex's income,
  $1,346.58 the trust's own.
- T3: other income $5,099.85, allocated $2,406.69 to Alex and $1,346.58 to Sam; taxable income $1,346.58, at the top
  rate: federal 33% $444.37, Ontario 20.53% $276.45, no minimum tax (20.5%, $276.05, under the regular federal tax):
  $720.83 (the two unrounded), paid in 2028, after the plan.
- Alex's T1: other income (line 13000) $2,406.69, no money with it.
- The trust's investments at the end of 2027: $106,930.72 less Sam's $2,549.93, $104,380.80.

Alex's and Jordan's tax is the personal tax calculator's, not worked here.

The engine agreed with every figure but 2027's, the hand check's own error: worked first without the trust's 2026 tax
paid out of its investments in 2027 ($5,125 of interest, Alex's $2,440.48, Sam's $1,342.26, $718.52 of tax); 2027 above
is reworked after the engine ran, with that payment. 2026's figures, each co-owner's half their own transfer, agreed as
first worked.

2026-11-15, a trust's payouts at the cent: the figures that moved, 2027's trust tax $720.83 to $720.82 and its
investments $104,380.80 to $104,380.79. The holdings' 2027 interest is $5,099.852494; the trust paid it out halved with
every digit ($2,549.926247 each); it is now paid to the cent, rounded down so no payout passes the income (s.
104(6)(b)), $5,099.85 in halves of $2,549.92 and $2,549.93, the fraction kept, and the year's figures that follow (the
tax and what it is paid out of) cross a half cent with it.
