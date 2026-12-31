# A family trust funded from an account, its minor beneficiary turning 18 in the plan: s. 74.1(2), 74.3(1)(a)

Worked from the law before the engine ran (2026-11-11). family-trust-funded-from-account-designated-persons with Casey
born July 1, 2009, so turning 18 on July 1, 2027. Alex and Sam (both born January 1, 1970, spouses since 2000, both
dying December 31, 2027); Casey, their child, a dependant. Alex holds a NON_REGISTERED account, $100,000 at a $100,000
adjusted cost base, earning 5% a year, all of it interest, reinvested. On January 1, 2026 Alex creates a family trust
and gives it the account's holdings; its beneficiaries are Sam and Casey (Alex is none, so s. 75(2) doesn't reach the
property). Its allocation pays Sam 60% and Casey 40% of what its investments earn (SHARES), the trust keeping nothing.
Inflation nil, Ontario. ITA s. 69(1)(b)(ii), (c), 74.1(1), (2), 74.3(1)(a), 74.5(5), (13), 104(6), (13), 248(5);
Interpretation Act s. 30; read in src/test/resources/law/.

## The law

- Sam (Alex's spouse, s. 74.5(5)(a)) and Casey (under 18 and not at arm's length, (b), until July 1, 2027) are
  designated persons in respect of Alex, so s. 74.3(1)(a) applies: for s. 74.1, each one's income for a year from the
  property is the lesser of (i) what s. 12(1)(m) includes from the trust in their income and (ii) their (i)'s share, of
  (B), the total of their own (i) and of each other person's "who is throughout the year a designated person", of the
  trust's income from the property (or property substituted for it, s. 248(5)) before s. 104(6).
- s. 74.1(2) makes a minor's income from it the transferor's "unless that person has, before the end of the taxation
  year, attained the age of 18 years"; a person attains an age at the start of the anniversary of their birth
  (Interpretation Act s. 30). Casey attains 18 on July 1, 2027: nothing of Casey's is Alex's in 2027.
- s. 74.1(1) makes Sam's Alex's while Alex is resident in Canada and Sam is Alex's spouse (all of both years).
- Neither payout is split income: interest on a portfolio, no amount of "split income" (c) names (s. 74.5(13)).

## 2026 (as family-trust-funded-from-account-designated-persons: Casey 16, then 17)

- The holdings earn $5,000 of interest, all from the property. Sam is paid $3,000, Casey $2,000 on December 31.
- (i) Sam $3,000, Casey $2,000; both designated throughout 2026, (B) $5,000 for each. Sam: the lesser of $3,000 and
  $5,000 x 3/5, $3,000; Casey: the lesser of $2,000 and $5,000 x 2/5, $2,000; both Alex's (s. 74.1(1), (2): Casey is 17
  at the year's end).
- T3: other income $5,000, all paid out and deducted, tax nil. The slips: Alex's $5,000 of other income (box 26); none
  for Sam or Casey. Alex's T1: line 13000 $5,000. Casey's $2,000 leaves the plan (TRUST_DEPENDANT_ALLOCATION $2,000).

## 2027

- The holdings earn 5% of $100,000: $5,000 of interest, reinvested. The property's part: 20/21 x $5,000 = $4,761.90
  (4,761.904761...; what the 2026 income bought isn't the property, s. 248(5), docs/model/trusts.md's convention).
- December 31: Sam is paid $3,000, Casey $2,000.
- Sam: (i) $3,000; Casey isn't a designated person throughout 2027 (18 from July 1), so (B) is Sam's alone, $3,000; (ii)
  $4,761.90 x 3,000/3,000 = $4,761.90; the lesser, $3,000, all Alex's.
- Casey: s. 74.3(1)(a) reaches Casey (a designated person at any time), (i) $2,000, (B) $2,000 + Sam's $3,000, (ii)
  $4,761.90 x 2/5 = $1,904.76; but Casey attained 18 before the end of 2027, so s. 74.1(2) doesn't deem it Alex's:
  Casey's $2,000 is Casey's own.
- T3: other income $5,000, all paid out and deducted, tax nil. Slips: Alex's $3,000 (box 26); Casey's $2,000; none for
  Sam.
- Alex's T1: line 13000 $3,000; Sam's T1: nothing from the trust, the $3,000 in the household's cash. Casey's $2,000
  leaves the plan (warned $2,000), Casey not taxed in the plan.
- The trust's investments at the end of 2027: $105,000 less $5,000, $100,000.

Alex's and Sam's tax is the personal tax calculator's, not worked here.
