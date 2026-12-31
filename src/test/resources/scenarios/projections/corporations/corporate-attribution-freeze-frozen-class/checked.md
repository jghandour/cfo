# A freeze's designated person a specified shareholder by the frozen class

Worked from the law before the engine ran (2026-11-12). ITA s. 74.4(2), (3), 74.5(5), 86 and s. 248(1) "specified
shareholder", read in src/test/resources/law/.

Alex holds 80 of HoldCo's 100 common shares and Sam, Alex's spouse (a designated person, s. 74.5(5)(a)), 20. Both freeze
HoldCo on January 1, 2026 (a CLASSIC freeze, appraised at $100,000): each exchanges their common for preferred shares
worth their part (s. 86), Alex's $80,000 and Sam's $20,000; Sam subscribes for 5 of the 100 new common shares and Jamie,
their adult child (not a designated person: s. 74.5(5)(b) reaches a child under 18), the other 95. HoldCo isn't a small
business corporation; nothing is paid on any share. The prescribed rate is 3% all of 2026 and 2027
(`tax/prescribed-rates.json`). Alex and Sam die at the end of 2027.

- Alex's freeze is a transfer of property to HoldCo, one of whose main purposes may be to benefit Sam, who takes some of
  the growth. Sam is a specified shareholder of HoldCo if she owns "not less than 10% of the issued shares of any class"
  at any time in the year (s. 248(1)): 5 of the 100 new shares is 5%, but the 20 shares of the frozen class (the plan
  keeps the preferred shares she received under the common, their growth class) are 20% of its 100: she is one ((a)).
- Alex's term: outstanding amount $80,000 (s. 74.4(3)(a)). 2026, (d): January 2 to December 31, 364 days, $80,000 × 3% ×
  364/365 = $2,393.42; no interest, dividends or split income ((e), (f), (g)): deemed $2,393.42 (line 12100), no tax.
  2027: $80,000 × 3% = $2,400.
- Sam's term: her designated persons are Alex (spouse) and no minor; Alex takes none of the new shares, so the freeze
  benefits no designated person in respect of Sam: nothing deemed.

Before the fix the engine tested Sam on the new shares alone (5%): nothing deemed to Alex.

Not checked by hand: 2027's returns (both die that year).
