Checked by hand (2026-11-12, worked from the law before the engine ran), the corporate attribution rule on a spouse who
is a specified shareholder only through a holding company (ITA s. 74.4(2)(a) and (d), s. 248(1) "specified shareholder",
read in src/test/resources/law/).

Alex transferred $100,000 of property to OpCo on December 31, 2025 for its 10 preferred shares. HoldCo holds all 100 of
OpCo's common shares and Sam, his spouse (a designated person, s. 74.5(5)), all 100 of HoldCo's. Neither is a small
business corporation. Nothing is paid on any share, and neither corporation has income. The prescribed rate is 3% all of
2026 and 2027 (`tax/prescribed-rates.json`).

- Sam holds no OpCo share herself, but "owns, directly or indirectly, at any time in the year, not less than 10% of the
  issued shares of any class" of it: all of OpCo's 100 common through HoldCo, which she owns whole. She is also a
  specified shareholder through HoldCo itself, a corporation related to OpCo (HoldCo controls it, s. 251(2)(b)(i)) and
  not a small business corporation, whose common she owns all of (s. 74.4(2)(a)'s reading of s. 248(1)).
- 2026, (d): $100,000 × 3% × 365/365 = $3,000; no interest received, no dividends ((e), (f)), Sam no split income ((g)):
  deemed interest $3,000, Alex's line 12100.
- Alex's 2026 return: $3,000 of income is below the basic personal amounts (federal $16,452, Ontario $12,989) and the
  health premium's $20,000: no tax.
- 2027, (d): $3,000 again.

Not checked by hand: 2027's returns (both die that year).
