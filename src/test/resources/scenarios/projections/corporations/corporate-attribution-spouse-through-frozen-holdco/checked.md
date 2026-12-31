# A spouse a specified shareholder only through a frozen holding company's new shares

Worked from the law before the engine ran (2026-11-12). ITA s. 74.4(2)(a) and (d), 74.5(5), s. 248(1) "specified
shareholder", read in src/test/resources/law/.

Alex transferred $100,000 of property to OpCo on December 31, 2025 for its 10 preferred shares. HoldCo holds all 100 of
OpCo's common shares; Alex held all 100 of HoldCo's common until HoldCo was frozen on January 1, 2026 (a CLASSIC freeze,
appraised at $200,000), when Sam, Alex's spouse (a designated person, s. 74.5(5)(a)), subscribed for its 100 new common
shares. HoldCo is a small business corporation (an input), so neither its freeze nor its shares count under s. 74.4(2)
(its opening words; its shares aren't counted as those of a related corporation, (a)'s reading of s. 248(1)); OpCo isn't
one. Nothing is paid on any share. The prescribed rate is 3% all of 2026 and 2027 (`tax/prescribed-rates.json`).

- Sam owns no OpCo share herself, but OpCo's 100 common indirectly through HoldCo, in her part of HoldCo's issued
  shares: 100 new shares of its 200 (Alex's 100 frozen, kept under the common), a half, so 50 of OpCo's 100 common, 50%:
  a specified shareholder of OpCo ((a)). (The part is by value, s. 256(1.2)(d): docs/model/corporate-attribution.md;
  HoldCo holds nothing, so with no assets to share every share is alike, the association's convention, and her part by
  value is her part by count. Reworked 2026-11-12 with the by-value reading: no figure moves. With assets below the
  frozen $200,000 her part is nil: corporate-attribution-spouse-through-frozen-holdco-by-value.)
- 2026, (d): $100,000 × 3% × 365/365 = $3,000; nothing reduces it: deemed interest $3,000 (line 12100), no tax.
- 2027: $3,000.

Before the fix the engine looked through HoldCo by its plan classes alone (Alex's 100 common): Sam owned nothing, nil
deemed.

Not checked by hand: 2027's returns (both die that year).
