# Funding dividends held to the contributor's income ceiling, with what s. 74.3 makes theirs of the trust's payout

Worked from the law before the engine ran (2026-11-15). funding-dividends-trust-pays-on-spouse-gift's plan (Alex and
Sam, spouses, both born 1966, retired January 1, 2026, both die December 31, 2026; $40,000 of spending; HoldCo, carrying
on no business, $500,000 of cash, its 100 common shares 50 Alex's and 50 the family trust's, the trust's shares bought
with $100 from Alex and $100 from someone outside the plan, Sam its only beneficiary), with no CDA, the chequing account
empty and Alex's TFSA holding $100,000, the funding order HoldCo's non-eligible dividends then the TFSA, and an income
ceiling of $15,000 on Alex (the engine's measure, the actual dividends received). ITA s. 12(1)(m), 74.1(1), 74.3(1)(a),
74.5(5), (13), 75(2), 104(6), (13), (19), (24), read in src/test/resources/law/.

## The dividend and whose income it is

- A dividend of D on the common shares on January 1 pays each holder half (OBCA s. 22(6)), all non-eligible (no GRIP, no
  CDA). Alex receives D/2. The trust pays its D/2 to Sam the day it receives it (s. 104(24), (13), (19)); the money
  comes to the household: D in all.
- s. 75(2) doesn't apply (Alex has no interest in the trust and no say, funding-dividends-trust-pays-on-spouse-gift).
- s. 74.3(1)(a): Sam's income from Alex's property is the lesser of (i) what s. 12(1)(m) includes in Sam's income from
  the trust, D/2 (not split income: no related business, s. 74.5(13) doesn't stop it), and (ii) the trust's income from
  the property and property substituted for it, half its D/2 (half the shares bought with Alex's $100) times Sam's (i)
  over the designated persons' (Sam's alone): D/4. The lesser, D/4, is Alex's income and not Sam's (s. 74.1(1)), the
  money Sam's.
- Alex's income from the dividend: D/2 + D/4 = 3D/4. Sam's: D/4.

## The ceiling

- Alex's ceiling is reached at 3D/4 = $15,000: D = $20,000. The class can pay no more without taking Alex past it,
  whoever's hands the money passes through (s. 74.3 reaches the trust's payout as it reaches Alex's own dividend).
- So $20,000 is drawn of HoldCo on January 1 ($10,000 to Alex, $10,000 to the trust, paid to Sam), and the other $20,000
  of the spending comes from the TFSA (a withdrawal is no income, s. 146.2(6)).
- Before this change the class's room counted only Alex's own shares: Alex's $15,000 on 50 of the 100 shares the
  household's taxpayers receive on (Alex's own and the trust's, allocated to Sam), $30,000 declared, Alex's income
  $15,000 + $7,500 = $22,500, past the ceiling.
- HoldCo: cash $500,000 - $20,000 = $480,000.

## The trust's 2026 T3

- Actual non-eligible dividends $10,000, all paid out and designated (s. 104(19)), deducted (s. 104(6)): taxable income
  nil, no tax.
- The slips: Alex's $5,000.00 actual (s. 74.3, "as that of the transferor", T4013); Sam's $5,000.00.

## The household's 2026 T1s

- Alex, line 12010: $10,000 (from HoldCo) + $5,000 (Sam's payout, s. 74.1(1)) = $15,000 actual.
- Sam, line 12010: $5,000 actual.

## The rest

The tax at the deaths and the shares' figures at them (December 31, 2026) are the engine's existing workings, read after
it ran, not checked here.

The engine agreed with every figure above worked before it ran.
