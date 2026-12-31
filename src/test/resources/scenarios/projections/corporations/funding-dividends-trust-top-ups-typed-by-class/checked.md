# Two top-ups on two classes the same day, a trust holding half of the first: each holder's part of its own dividend's types

Worked from the law before the engine ran (2026-11-15). funding-dividends-trust-top-ups-typed-when-paid's plan (Alex and
Sam, born 1966, retired, no other income, both living through 2027; HoldCo with $500,000 of cash and no business, so no
TOSI; a $10,000 GRIP; no living to pay), with HoldCo's class A held 50 shares by Alex and 50 by the family trust (Alex
its only beneficiary), its class B 100 shares by Sam, and two income targets on HoldCo's GRIP then non-eligible
dividends, both filled December 31: Alex's taxable income topped up to $36,800, then Sam's to $34,500. Only 2026 is
checked.

## The dividends

- A dividend on class A pays each of its shares alike (OBCA s. 22(6)): Alex half, the trust half, which it pays out to
  Alex the day it receives it (s. 104(24), (13)), designating each type as received (s. 104(19)); class B is Sam's
  alone, and a class may be paid to the exclusion of another (s. 22(4)(a)).
- Alex's top-up D1 on class A is designated eligible when it's paid (s. 89(14)), up to the GRIP the dividends before it
  leave (the plan's designation policy, docs/model/corporations.md): D1 = X, $10,000 eligible, X - $10,000 non-eligible,
  each holder's half of it of those types alike: Alex $5,000 eligible directly and $5,000 through the trust. Taxable
  1.38 x $10,000 + 1.15 x (X - $10,000) = $36,800 (gross-ups 38% and 15%, s. 82(1)(b)), so X = $30,000: Alex $15,000
  from HoldCo ($5,000 eligible, $10,000 non-eligible) and the trust $15,000 alike, paid out to Alex.
- Sam's top-up D2 on class B, paid after D1 took the GRIP, is non-eligible: 1.15 x D2 = $34,500, D2 = $30,000. Nothing
  paid later moves D1's types: the trust's $5,000 of eligible dividends stays its receipt and its designation to Alex,
  as paid.
- Alex: $10,000 eligible and $20,000 non-eligible, taxable $13,800 + $23,000 = $36,800.00; Sam: $30,000 non-eligible,
  taxable $34,500.00.
- Declared $60,000; HoldCo's cash $440,000; no excessive designation (s. 89(1)): the year-end GRIP $10,000, 2027's
  opening nil once 2026's eligible dividends come off it (s. 89(1) "general rate income pool", E).

## The trust's 2026 T3

Eligible dividends $5,000.00 and other than eligible $10,000.00, all paid out to Alex and designated (s. 104(19)),
taxable income nil, no tax; Alex's slip: eligible $5,000.00 (taxable $6,900.00), other than eligible $10,000.00 (taxable
$11,500.00).

The engine agreed, every figure to the cent (2027: D1 $32,000 non-eligible, D2 $30,000; HoldCo's cash $378,000).

Before the fix (types kept by corporation and day, each holder's part of the day's mix), the trust's part of D1 was
re-shared after D2 by the day's mix, its eligible part falling ($2,458.34, D2 sized on the same mix) with no cash to
take back: the projection failed ("A trust's payout moved after it was paid").
