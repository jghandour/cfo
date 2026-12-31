Checked by hand (2026-11-12, worked from the law before the engine ran), the corporate attribution rule on a spouse from
whom the transferor separates (ITA s. 74.4(2)(a) and (d), s. 74.5(4), read in src/test/resources/law/).

Alex transferred $100,000 of property to OpCo on December 31, 2025 for its 10 preferred shares. HoldCo holds all 100 of
OpCo's common shares and Sam, his spouse (a designated person, s. 74.5(5)), all 100 of HoldCo's: she is a specified
shareholder of OpCo (projections/corporations/corporate-attribution-spouse-through-holdco). Neither is a small business
corporation. Nothing is paid on any share, and neither corporation has income. The prescribed rate is 3% all of 2026 and
2027 (`tax/prescribed-rates.json`). Alex and Sam separate on October 1, 2026, their first day apart, and don't
reconcile.

- s. 74.5(4): "no amount shall be included ... under subsection 74.4(2) in respect of a designated person ... who is the
  spouse ... for any period throughout which the individual is living separate and apart from the designated person by
  reason of a breakdown of their marriage". The words give a period, not a year, and ask no election: from October 1
  nothing is included in respect of Sam, though, married, she is still Alex's spouse.
- 2026, (d): $100,000 × 3% × 273/365 (January 1 to September 30) = $2,243.84; no interest received, no dividends ((e),
  (f)), Sam no split income ((g)): deemed interest $2,243.84, Alex's line 12100. Below the basic personal amounts and
  the health premium's $20,000: no tax.
- 2027: nil (living apart all year).

Not checked by hand: 2027's returns (both die that year), and what the separation does elsewhere.
