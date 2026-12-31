# A family trust funded from an account, its beneficiaries the owner's spouse and minor child: s. 74.3(1)(a)

Worked from the law before the engine ran (2026-11-11). Alex and Sam (both born January 1, 1970, spouses since 2000,
both dying December 31, 2027); Casey, their child, born January 1, 2015, a dependant. Alex holds a NON_REGISTERED
account, $100,000 at a $100,000 adjusted cost base, earning 5% a year, all of it interest, reinvested. On January 1,
2026 Alex creates a family trust and gives it the account's holdings; its beneficiaries are Sam and Casey (Alex is none,
so s. 75(2)(a)(i) doesn't reach the property, nor (a)(ii) or (b): nothing gives Alex a say). Its allocation pays Sam 60%
and Casey 40% of what its investments earn (SHARES), the trust keeping nothing. Inflation nil, Ontario. ITA s.
69(1)(b)(ii), (c), 74.1(1), (2), 74.3(1)(a), 74.5(5), (13), 104(6), (13), 120.4(1) "split income", 248(5), read in
src/test/resources/law/.

## The gift (January 1, 2026)

- At its value, $100,000, its cost $100,000 (s. 69(1)(b)(ii)): no gain. The trust's cost $100,000 (s. 69(1)(c)).
- Alex has transferred property to a trust in which Sam and Casey, each a designated person in respect of Alex (s.
  74.5(5): (a) Alex's spouse; (b) under 18 and not dealing with Alex at arm's length), are beneficially interested, so
  s. 74.3(1)(a) applies: for s. 74.1, each one's income for a year from the property is the lesser of (i) what s.
  12(1)(m) includes from the trust in their income and (ii) their (i)'s share, of all (i)s of those designated
  throughout the year, of the trust's income from the property (or property substituted for it, s. 248(5)) before s.
  104(6). Neither payout is split income: the trust's income is interest on a portfolio, no amount (c) of "split income"
  names, so s. 74.5(13) doesn't take it out.

## 2026

- The holdings earn $5,000 of interest, reinvested: value and cost base $105,000. All of it is income from the property
  (until then the property is all the trust holds). Of the $105,000, the property is $100,000 after it, 20/21: what the
  income buys isn't the property (s. 248(5); the convention docs/model/trusts.md names).
- December 31: Sam is paid $3,000, Casey $2,000, sold out of the holdings at cost (no gain): $100,000 left, the property
  still 20/21 of it (the sale takes both by their shares, the convention).
- s. 74.3(1)(a): (i) Sam $3,000, Casey $2,000; both designated persons throughout 2026, so (B) is $5,000; the trust's
  income from the property $5,000. Sam: the lesser of $3,000 and $5,000 x 3,000/5,000, $3,000; Casey: the lesser of
  $2,000 and $2,000. s. 74.1(1): Sam's $3,000 relates to a period in which Alex is resident in Canada and Sam is Alex's
  spouse (all of 2026), so it's Alex's income and not Sam's. s. 74.1(2): Casey is under 18 and not at arm's length with
  Alex, and hasn't turned 18 before the year's end, so Casey's $2,000 is Alex's too.
- T3: other income $5,000, all paid out and deducted (s. 104(6)), taxable income nil, tax nil. The slips (T4013: "Issue
  a T3 slip reporting the income as that of the transferor"): Alex's, $5,000 of other income (box 26); none for Sam or
  Casey.
- Alex's T1: other income (line 13000) $5,000: Sam's $3,000 comes into the household's cash, Casey's $2,000 leaves the
  plan with Casey (a dependant, warned TRUST_DEPENDANT_ALLOCATION $2,000). Sam's T1: nothing from the trust.

## 2027

- The holdings earn 5% of $100,000: $5,000 of interest, reinvested ($105,000). The property's part: 20/21 x $5,000 =
  $4,761.90 (4,761.904761...).
- December 31: Sam is paid $3,000, Casey $2,000.
- s. 74.3(1)(a): (i) Sam $3,000, Casey $2,000, (B) $5,000 (Casey is 12, Sam a spouse all year); (ii) $4,761.90. Sam: the
  lesser of $3,000 and $4,761.90 x 3/5 = $2,857.14 (2,857.142857...): $2,857.14 Alex's, $142.86 Sam's. Casey: the lesser
  of $2,000 and $4,761.90 x 2/5 = $1,904.76 (1,904.761904...): $1,904.76 Alex's, $95.24 Casey's. The attribution periods
  run to the deaths on December 31, the day the payouts are made (the day of death the last lived), so both are within
  them.
- T3: other income $5,000, all paid out and deducted, tax nil. Slips: Alex's $4,761.90; Sam's $142.86; Casey's $95.24.
- Alex's T1: line 13000 $4,761.90; Sam's T1: line 13000 $142.86, the $3,000 in the household's cash. Casey's $2,000
  leaves the plan, warned.
- The trust's investments at the end of 2027: $105,000 less $5,000, $100,000.

Alex's and Sam's tax is the personal tax calculator's, not worked here.
