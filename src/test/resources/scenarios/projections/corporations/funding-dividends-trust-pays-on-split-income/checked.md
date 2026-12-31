# Funding dividends on a class a family trust holds half of, paid on to Alex free of TOSI and to Sam as split income

Worked from the law before the engine ran (2026-11-11). funding-dividends-trust-pays-on's plan with three changes:
HoldCo carries on a business (its $100,000 business income), Alex works in it (`activeInBusiness`: 20 hours a week that
year and the five before, s. 120.4(1.1)(a)), and Alex and Sam live through 2027 (born 1966, 61 years), so 2026's tax is
owed April 30, 2027, not settled at a death in the year. Alex holds 50 of HoldCo's 100 common shares, the family trust
(Alex and Sam its beneficiaries, EQUAL) the other 50; a $10,000 capital dividend account; $40,000 of living on January
1, 2026, with nothing but HoldCo to draw on. Ontario. Only 2026 is checked: 2027's figures (its living and 2026's tax
drawn, the deaths) are the engine's.

## The dividend

As funding-dividends-trust-pays-on's: each holder's half of each type alike (OBCA s. 22(6)), the trust paying out its
non-eligible half the day it receives it (s. 104(24), (13), (19)) and keeping its capital half (s. 83(2)). The household
receives Alex's half, D/2, and the trust's non-eligible half, (D - $10,000)/2: D - $5,000 = $40,000, so D = $45,000.
Whether what the trust pays Sam is split income doesn't change the cash it pays.
- Alex: $22,500 from HoldCo ($5,000 capital, $17,500 non-eligible). The trust: $22,500 ($5,000 capital, kept; $17,500
  non-eligible, $8,750 each to Alex and Sam).

## TOSI (s. 120.4(1))

- Alex: HoldCo's business is an excluded business of Alex's ("excluded business" (a): actively engaged on a regular,
  continuous and substantial basis, `activeInBusiness`), so neither the dividend on Alex's own shares nor what the trust
  pays Alex is split income ("excluded amount" (e)(ii)).
- Sam: the $8,750, designated (s. 104(19)), is a taxable dividend received in respect of a private corporation's shares:
  "split income" (a)(i). HoldCo's business is a related business in respect of Sam (Alex, Sam's spouse, a source
  individual, actively engaged in it, (a)(ii) of the definition); not Sam's excluded business; no excluded shares (the
  share is the trust's, (g)(i)); no reasonable return given; the spouse's exclusion (s. 120.4(1.1)(c)) needs Alex 64
  before the year (Alex attained 59 before it). Split income: $8,750 actual, $10,062.50 taxable. Warned.

## The trust's 2026 T3

As funding-dividends-trust-pays-on's before its death-year draw: $17,500 of non-eligible dividends, all paid out and
designated, taxable income nil, no tax; the $5,000 capital dividend kept (cash at the year end). Slips, Alex and Sam
each: other than eligible dividends, actual $8,750.00, taxable $10,062.50.

## Sam's 2026 T1

- Line 12010 $10,062.50, all split income (T1206), deducted (s. 20(1)(ww), line 23200): net and taxable income nil.
- Federal (s. 120.4(2)): 33% x $10,062.50 = $3,320.625, less the dividend tax credit on it (s. 120.4(3)) 9/13 x
  $1,312.50 = $908.6538: $2,411.9712.
- Ontario (Taxation Act, 2007 s. 12.1(2)): 20.53% x $10,062.50 = $2,065.83125, less the s. 19.1 credit on it 2.9863% x
  $10,062.50 = $300.4969 (s. 12.1(4)): $1,765.3344. Tax reduction nil (twice the basic reduction is less than the tax).
  Health premium on taxable income plus the split income (s. 24(0.1)), $10,062.50, under $20,000: nil.
- Total $4,177.3056, $4,177.31, owed April 30, 2027.

## Alex's 2026 T1

- Line 12010: $17,500 from HoldCo + $8,750 through the trust = $26,250 actual, $30,187.50 taxable.
- Sam's income for the spouse amount is read as if nothing were deductible under s. 20(1)(ww) (s. 118(4)(a.2); Taxation
  Act, 2007 s. 8 para. 6): $10,062.50, as in funding-dividends-trust-pays-on, where it was Sam's net income.
- Federal: 14% x $30,187.50 = $4,226.25, less the basic personal amount, the spouse amount and the dividend tax credit
  9/13 x $3,937.50 = $2,725.96: nil. Ontario: 5.05% x $30,187.50 = $1,524.47, less the basic personal amount and the
  dividend tax credit 2.9863% x $30,187.50 = $901.49: nil. Health premium on taxable income between $25,000 and $36,000:
  $300.00 (s. 24).
- Total $300.00, owed April 30, 2027.

First set up with Alex's `activeIn` (actively engaged on a regular basis, "related business" (a)(ii), not the 20 hours
of "excluded business"): the engine then drew nothing, rightly, both holders' dividends split income (Sam's interest in
the trust deriving its value from HoldCo's shares, "related business" (c)), and a class none of whose taxpayer holders
is free isn't drawn (docs/model/corporations.md, Conventions). `activeInBusiness` instead, before any figure was read.

The engine agreed with every figure above (Sam's split income $10,062.50, its tax $4,177.31; Alex's $300.00).

2026-11-15, the dividends at the cent: only 2027 moves, whose figures are the engine's (its draws sized by the funding
search; 2026, the year checked, is unchanged). Each of 2027's draws is paid to the cent alike to Alex and the trust
(OBCA s. 22(6)), $23,955.22 to each over the year, $47,910.44 declared. The trust pays each draw out the day it receives
it, equally at the cent (EQUAL, Money.sharedAtTheCent: Alex, the first, the half rounded down, Sam the rest); two of the
draws are odd in the cent, so its T3 slips are Alex $11,977.60 and Sam $11,977.62 (taxable $13,774.24 and $13,774.26).
Each T1 now reads the trust's slip, where the household had counted straight-line halves the slip rounded (Alex's read
$11,977.61, Sam's $11,977.61 against the trust's $11,977.62): Alex $23,955.22 + $11,977.60 = $35,932.82 of non-eligible
dividends, taxable 1.15 x $35,932.82 = $41,322.74; Sam $13,774.26. Alex's draw falls by a cent with it ($23,955.22, was
$23,955.23); HoldCo's chequing ($586,393.67) and the shares at the death ($292,096.84) follow. Nothing else moved but
what follows from these.
