Checked by hand (2026-11-12, worked from the law before the engine ran), the corporate attribution rule on a transferor
who is away part of the year (ITA s. 74.4(2)(b) and (d), read in src/test/resources/law/).

Alex (66) transferred $100,000 of property to OpCo on December 31, 2025 for its 10 preferred shares. HoldCo holds all
100 of OpCo's common shares and Sam, his spouse (a designated person, s. 74.5(5)), all 100 of HoldCo's: she is a
specified shareholder of OpCo (projections/corporations/corporate-attribution-spouse-through-holdco). Neither is a small
business corporation. Nothing is paid on any share, and neither corporation has income. The prescribed rate is 3% all of
2026 and 2027 (`tax/prescribed-rates.json`). Alex ceases to reside in Canada on April 1, 2026 and resumes residence on
July 1, 2026.

- s. 74.4(2) applies only for a period "throughout which ... (b) the individual was resident in Canada": not April 1 to
  June 30 (91 days), so January 1 to March 31 and July 1 to December 31, 274 days.
- 2026, (d): $100,000 × 3% × 274/365 = $2,252.05; no interest received, no dividends ((e), (f)), Sam no split income
  ((g)): deemed interest $2,252.05, Alex's line 12100.
- 2027, (d): $3,000.

Not checked by hand: Alex's returns (his part-year residence and emigration), and 2027's (both die that year).
