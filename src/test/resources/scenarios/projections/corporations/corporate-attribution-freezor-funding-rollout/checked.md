# A freezor's funding dividends on a class part of which they didn't freeze

Worked from the law before the engine ran (2026-11-12) for 2026's attribution, its dividend and its tax; 2027's deemed
interest worked too, the rest of 2027 (the deaths) the engine's existing workings, read after it ran. ITA s. 74.4(1),
(2), (3), 74.5(5), 82(1), 86, 107(2), read in src/test/resources/law/.

Alex (56) holds 50 of HoldCo's 100 common shares, the family trust the other 50, Alex its only beneficiary. HoldCo
($202,000 of cash, no returns) is frozen on January 1, 2026 (a CLASSIC freeze, appraised at $100,000), and Sam, Alex's
spouse (a designated person, s. 74.5(5)(a)), subscribes for its 100 new shares. On March 31, 2026 the trust distributes
all its HoldCo shares to Alex (s. 107(2): at their cost, no gain). The household's $2,000 of living each June 1 is drawn
as non-eligible dividends from HoldCo. The prescribed rate is 3% all of 2026 and 2027.

## The freeze

- Alex is the freezor: the only taxpayer holding growth shares on January 1 (the trust isn't one). Alex's 50 common are
  exchanged for preferred shares worth the $100,000 appraisal (s. 86), excluded consideration (s. 74.4(1)): the
  outstanding amount is $100,000 (s. 74.4(3)(a)). The trust's 50 common aren't frozen.
- From March 31 Alex holds the 50 frozen shares and the trust's 50 common, growth shares received after the freeze, not
  as consideration for it nor substituted for those that were.
- Sam holds all the new shares: a specified shareholder ((a)), receiving no dividend ((g) nil).

## 2026

- June 1: HoldCo declares the $2,000 on the common shares, which the trust's rollout leaves all Alex's: a non-eligible
  dividend, $2,300 grossed up (s. 82(1)(b)). Half of it is on the 50 frozen shares, half on the 50 received from the
  trust.
- (d): January 2 to December 31, 364 days: $100,000 × 3% × 364/365 = $2,991.78.
- (f): only the dividend on the frozen shares: $2,300 × 50/100 = $1,150.
- Deemed interest $2,991.78 − $1,150 = $1,841.78 (line 12100). Alex's income: $2,300 + $1,841.78 = $4,141.78, below the
  basic personal amount: no tax, so the $2,000 drawn is the year's living. (Taking all of Alex's dividends from HoldCo
  as on the frozen shares, as the engine did before: (f) $2,300, $691.78 deemed. Weighting by Alex's shares on January
  1, before the rollout, all frozen: the same.)

## 2027

- June 1: $2,000 more, half on the frozen shares: (d) $100,000 × 3% × 365/365 = $3,000, (f) $1,150, $1,850 deemed.

The engine agreed with every figure above worked before it ran: 2026 $1,841.78 deemed, no tax; 2027 $1,850 deemed.
