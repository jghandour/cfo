# Funding dividends paid on by a trust Alex gave to, for Sam: s. 74.3 on the funding's part

Worked from the law before the engine ran (2026-11-11). funding-dividends-trust-pays-on's plan (Alex and Sam, spouses,
both born 1966, retired January 1, 2026, both die December 31, 2026; $40,000 of spending with nothing but HoldCo to draw
on; HoldCo, carrying on no business, $500,000 of cash and a $10,000 capital dividend account, its 100 common shares 50
Alex's and 50 the family trust's; funding by dividends in the default order), with the trust's beneficiary Sam alone
(its allocation left out: EQUAL, all to Sam) and its 50 shares bought with two gifts on January 1, 2026: $100 from Alex
and $100 from someone outside the plan. ITA s. 12(1)(m), 74.1(1), 74.3(1)(a), 74.5(5), (13), 75(2), 83(2), 104(6), (13),
(19), (24), read in src/test/resources/law/.

## s. 75(2) doesn't apply

Alex has no interest in the trust, so the shares can't revert to Alex ((a)(i)), and the deed gives Alex no say
(`contributorDetermines` false: (a)(ii), (b)).

## The dividend

- The household needs $40,000 on January 1. A dividend of D on the common shares (D over the $10,000 CDA) is $10,000
  capital and D - $10,000 non-eligible, each holder's half of each type alike (OBCA s. 22(6)). The trust keeps its
  capital half (no income, s. 83(2)) and pays its non-eligible half to Sam the day it receives it (s. 104(24), (13),
  (19)); the money comes to the household. The household receives Alex's D/2 and the trust's (D - $10,000)/2: D -
  $5,000 = $40,000, D = $45,000 before the tax at the deaths (below).

## s. 74.3(1)(a) on Sam's payouts

- Alex transferred property (the $100) to a trust in which Sam, Alex's spouse all year (a designated person, s.
  74.5(5)(a)), is beneficially interested. Sam's income from the property for s. 74.1(1) is the lesser of
  - (i) what s. 12(1)(m) includes in Sam's income from the trust for the year: the whole non-eligible half paid, (D -
    $10,000)/2 (not split income: HoldCo carries on no business, so no related business, s. 74.5(13) doesn't stop it);
    and
  - (ii) the trust's income for the year from the property or property substituted for it (the shares, half bought with
    Alex's $100, half with the other $100) before s. 104(6): half the trust's (D - $10,000)/2, times (A) over (B), Sam's
    (i) over the designated persons' (Sam's alone): (D - $10,000)/4.
- The lesser is (D - $10,000)/4, the year's figures (the dividend is the funding's, drawn in the year: s. 74.3 weighs
  the year's totals, so the household counts it as it's drawn). s. 74.1(1) makes it Alex's income, "and not of" Sam:
  spouses all year, Alex resident in Canada. The money stays Sam's.
- So of the trust's non-eligible half, half is Alex's income and half Sam's: as in funding-dividends-trust-pays-on,
  where each was paid half. Every T1 figure is that scenario's.

## The tax at the deaths

funding-dividends-trust-pays-on's: Alex's final return carries $17,650 + $8,825 of non-eligible dividends (actual), its
Ontario Health Premium $300 the only tax, paid in the year and drawn as a second, non-eligible dividend: D = $45,300.
- Alex: $22,650 from HoldCo ($5,000 capital, $17,650 non-eligible). The trust: $22,650 ($5,000 capital kept, $17,650
  non-eligible paid to Sam). The household: $22,650 + $17,650 = $40,300.
- HoldCo: cash $454,700, CDA nil.

## The trust's 2026 T3

- Actual non-eligible dividends $17,650 (taxable $20,297.50), all paid out and designated (s. 104(19)), deducted (s.
  104(6)): taxable income nil, no tax. It keeps the $5,000 capital dividend (cash at the year end).
- The slips (T4013, Transfers and loans of property: the income s. 74.3 makes the transferor's reported "as that of the
  transferor"): Alex's $8,825.00 actual, $10,148.75 taxable; Sam's $8,825.00, $10,148.75.

## The household's 2026 T1s

- Alex, line 12010: $17,650 (from HoldCo) + $8,825 (Sam's payout, s. 74.1(1)) = $26,475 actual, $30,446.25 taxable.
- Sam, line 12010: $8,825 actual, $10,148.75 taxable.
- Their tax: funding-dividends-trust-pays-on's, $300 (Alex's health premium).

Before the fix the household counted none of the trust's part as the funding was drawn (TrustPayouts.paidOnShares gave
no shares where a payout was s. 74.3's), so it drew more of HoldCo.
