# A family trust funded from an account, a fund's gains designated to it: income from the property in s. 74.3(1)(a)(ii)

Worked from the law before the engine ran (2026-11-11). Alex and Sam (both born January 1, 1970, spouses since 2000,
both dying December 31, 2027). Alex holds a NON_REGISTERED account, $100,000 at a $100,000 adjusted cost base, returning
5% a year, of which 1% is interest and 4% capital gains distributed (nothing left to the units' price), reinvested. On
January 1, 2026 Alex creates a family trust and gives it the account's holdings; its one beneficiary is Sam (Alex is
none, so s. 75(2) doesn't reach the property). Its allocation pays Sam all its investments earn (SHARES). Inflation nil,
Ontario. ITA s. 3, 12(1)(m), 38, 69(1)(b)(ii), (c), 74.1(1), 74.2(1), 74.3(1), 74.5(5), (13), 104(6), (13), (21), 111,
248(5), read in src/test/resources/law/.

## The reading

A fund's capital gains distributed to the trust are designated by the fund (s. 104(21)): s. 104(13)(a) includes the
amount in the trust's income for its units, and s. 104(21) deems it a taxable capital gain only "for the purposes of
sections 3 and 111" (docs/model/spousal-attribution.md). For s. 74.3(1)(a)(ii), "the income of the trust for the year
from the property", it is income from the units: the taxable part (half, s. 38(a)), as s. 104(13)(a) includes it. The
trust's own designation of it to Sam (s. 104(21)) keeps it out of (a)(i) (s. 12(1)(m)(i)) and puts it in (b), whose (ii)
is the trust's gains from disposing of the property, none here.

## The gift (January 1, 2026)

- At its value, $100,000, its cost $100,000 (s. 69(1)(b)(ii)): no gain. The trust's cost $100,000 (s. 69(1)(c)).
- Sam is a designated person in respect of Alex (s. 74.5(5)(a)), beneficially interested: s. 74.3(1) applies.

## 2026

- The holdings earn $1,000 of interest and $4,000 of capital gains distributed, reinvested: value and cost base
  $105,000. All of it is income of the property (all the trust held); what it buys isn't the property (s. 248(5); the
  convention docs/model/trusts.md names): the property is $100,000 / $105,000 = 20/21 of the holdings.
- December 31: Sam is paid the $1,000 of interest and designated the $4,000 of gains, $5,000 sold at cost (no gain):
  $100,000 left, the property 20/21 of it.
- (a): (i) $1,000; (ii) $1,000 + $2,000 = $3,000. The lesser, $1,000, Alex's by s. 74.1(1). (b): no gain from disposing
  of the property: Sam's $4,000 his.

## 2027

- The holdings earn $1,000 of interest and $4,000 of gains distributed, 20/21 of each from the property: $952.38
  (952.380952...) and $3,809.52, its taxable part $1,904.76 (1,904.761904...). Value and cost base $105,000.
- December 31: Sam is paid $1,000 of interest and designated $4,000 of gains, sold at cost: $100,000 left.
- (a): (i) $1,000 (s. 12(1)(m)(i) leaves out the gains); (ii) $952.38 + $1,904.76 = $2,857.14 (no other designated
  person). The lesser, $1,000: all Sam's interest is Alex's (s. 74.1(1), spouses all year, Alex resident, the payout on
  the day of death, within the period). Without the gains in (ii) it would be $952.38, $47.62 Sam's.
- (b): (i) $4,000; (ii) nil (no disposition at a gain): nothing of Sam's gains is Alex's.
- T3: other income $1,000 and taxable capital gains $2,000, all paid out and designated (s. 104(6), (21)), tax nil.
  Slips: Alex's, other income $1,000 (box 26); Sam's, capital gains $4,000 (box 21).
- Alex's T1: line 13000 $1,000; Sam's: line 17600 (Schedule 3) $4,000, taxable $2,000; the $5,000 in the household's
  cash.

Alex's and Sam's tax is the personal tax calculator's, not worked here.
