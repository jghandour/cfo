# A family trust's 21-year day on an account a spouse funded half of: s. 74.2(1) on the funder's share of s. 75(2)'s gain

Worked from the law before the engine ran (2026-11-11). Alex and Sam (both born January 1, 1970, spouses since 2000,
both dying December 31, 2027); Casey, their child, born January 1, 2015, a dependant. Alex holds a NON_REGISTERED
account, $50,000 at a $50,000 cost base, growing 10% a year, nothing distributed; on January 1, 2026 Sam gives Alex
$50,000 for it. A family trust created December 31, 2005 (its beneficiaries Alex, with a capital interest, the default,
and Casey) is given the account's holdings on January 1, 2026, after the day's payments. Inflation nil, Ontario. ITA s.
69(1)(b)(ii), (c), 74.2(1), (2), 74.3(1), 75(2), 104(4)(b), 248(5), read in src/test/resources/law/.

## The gift (January 1, 2026)

- Sam's $50,000 is property Sam transferred to Alex, Sam's spouse: half the account, $100,000, from January 1 (Funders:
  1/2 at the transfer).
- At its value, $100,000, its cost $100,000 (s. 69(1)(b)(ii)): no gain. The trust's cost $100,000 (s. 69(1)(c)).
- Alex is a capital beneficiary, so the trust holds the property on condition that it may revert to Alex (s.
  75(2)(a)(i)): any taxable capital gain from its disposition is Alex's while Alex exists and is resident in Canada.

## The 21-year day (December 31, 2026)

- s. 104(4)(b): 21 years after December 31, 2005, the trust is deemed to dispose of its capital property at the end of
  the day for its fair market value, $110,000 (a year's 10%), and reacquire it at that: a $10,000 capital gain, all from
  the property Alex transferred (nothing distributed, nothing kept bought in: the holdings are all of it).
- s. 75(2): Alex is alive and resident at the end of the day, so the $10,000 gain is Alex's ($5,000 taxable), no gain of
  the trust's (its T3: the gain attributed to Alex, tax nil).
- s. 74.2(1)(a): of Alex's gain, the half from property Sam transferred, $5,000 ($2,500 taxable), is from a disposition
  of lent or transferred property occurring in the attribution period (Sam resident, the two spouses all year): s. 75(2)
  deems "any taxable capital gain or allowable capital loss from the disposition of the property" the person's: it names
  the property, and s. 74.2(1)(a)(i) and (ii) reach "the recipient's taxable capital gains [and
  allowable capital losses] ... from dispositions of property ... that is lent or transferred property or property
  substituted therefor" without asking who disposed of it (s. 74.2(2) is for ss. 110.6 to 110.62 and narrows nothing).
  Deemed Sam's taxable capital gain, and by (e) not Alex's.
- So 2026: Alex a $5,000 capital gain ($2,500 taxable, T1 line 12700), Sam $5,000 ($2,500 taxable). Re-checked
  2026-11-11: a first re-check gave Sam none of it (reading s. 75(2)'s gain as naming no property); s. 75(2) names it,
  so the split stands.

## 2027

- The holdings, reacquired at $110,000, grow to $121,000: nothing distributed or disposed of, no income. No T3 tax.

Alex's and Sam's tax are the personal tax calculator's, not worked here.

## 2026-11-11: the 21-year warning says what s. 75(2) attributes

TRUST_21_YEAR_DISPOSITION's message said the gain "is kept and taxed in the trust"; here s. 75(2) makes all of it the
contributor's, so it now says the gain is the contributors', on their returns, the trust keeping none (its amount, the
tax it adds to the trust's, nil as before). Re-recorded: the message only.
