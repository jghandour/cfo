Checked by hand (2026-11-12), worked from the law before the engine ran: the corporate attribution rule (ITA s. 74.4(2))
where the designated person becomes a specified shareholder by inheriting at the transferor's death (s. 248(1)
"specified shareholder", s. 70(5)(b), read in src/test/resources/law/).

Alex (50) transferred $100,000 of property to OpCo on November 13, 2025 for its one preferred share (excluded
consideration, s. 74.4(1)(b)) and holds all its 100 common shares; Sam, his wife, holds none. OpCo, $100,000 of cash and
no business, isn't a small business corporation. Alex dies December 31, 2026 (a death in the plan is at its day's end),
his shares to Sam by his will (the rollovers' spouse, s. 70(6)). The prescribed rate is 3% all of 2026
(`tax/prescribed-rates.json`).

- Sam is a specified shareholder of OpCo in 2026: she owns, at a time in the year, the end of December 31, from Alex's
  death (s. 70(5)(b): acquired "at the time of the death"), all 100 common shares, not less than 10% of a class (s.
  248(1) "specified shareholder": "at any time in the year"). She is a designated person all year (s. 74.5(5)(a), his
  spouse), Alex resident, OpCo no small business corporation: the period of s. 74.4(2) is the whole of 2026.
- 2026, (d): $100,000 × 3% × 365/365 = $3,000. (e), (f), (g): no interest, no dividends: nil. Deemed interest on Alex's
  2026 (terminal) return $3,000; his tax nil ($3,000 under the basic personal amounts, under the health premium's
  $20,000).
- 2027: Alex is dead, no return, nothing deemed.

Before the fix the engine read Sam as holding nothing in 2026 (Alex's shares as entered all year) and deemed nothing.
