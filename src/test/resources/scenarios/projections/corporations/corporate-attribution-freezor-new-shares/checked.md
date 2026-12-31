# A freezor among the freeze's new shareholders, with dividends on a class they didn't freeze

Worked from the law before the engine ran (2026-11-12). ITA s. 74.4(2), (3), 74.5(5), 82(1), 86, read in
src/test/resources/law/.

Alex holds 10 common shares of HoldCo (growth shares) and 10 "fixed" preferred shares redeemable for $50,000. HoldCo is
frozen on January 1, 2026 (a CLASSIC freeze, appraised at $100,000): Alex's 10 common, the only growth shares, are
exchanged for preferred shares worth $100,000 (s. 86), and Alex and Sam, Alex's spouse (a designated person, s.
74.5(5)(a)), subscribe for 50 new common shares each. The fixed preferred shares aren't growth shares and aren't
exchanged. On July 1, 2026 HoldCo pays a $2,000 non-eligible dividend on the common (the frozen shares, now the
preferred Alex received for them) and a $2,000 one on the fixed preferred shares, all Alex's. No returns or inflation;
the prescribed rate is 3% all of 2026 and 2027 (`tax/prescribed-rates.json`). Alex and Sam die at the end of 2027.

- The freeze is a transfer of Alex's growth shares to HoldCo on January 1, 2026 for its preferred shares, excluded
  consideration (s. 74.4(1)): the outstanding amount is their $100,000 value (s. 74.4(3)(a)), no other consideration.
- Sam holds 50 of the 100 new common shares, at least 10% of a class: a specified shareholder ((a)). Sam receives no
  dividend, so (g) is nil.
- 2026, (d): from the day after the transfer, January 2, to December 31, 364 days: $100,000 × 3% × 364/365 = $2,991.78.
- (f) takes off only taxable dividends "on shares that were received from the corporation as consideration for the
  transfer ... or on shares substituted therefor" (s. 74.4(2)(f)): the $2,000 on the frozen shares, grossed up 15% (s.
  82(1)(b)), $2,300. The $2,000 on the fixed preferred shares isn't on them; nor would anything be on Alex's new common,
  on which nothing is paid.
- Deemed interest $2,991.78 − $2,300 = $691.78 (line 12100). Alex's 2026 income: $4,000 of dividends grossed up to
  $4,600, plus $691.78, $5,291.78. (Taking all of Alex's dividends from HoldCo as on the frozen shares, as the engine
  did before: (f) $4,600, more than (d), nothing deemed.)
- 2027 has no dividends: (d) $100,000 × 3% × 365/365 = $3,000, all deemed.
