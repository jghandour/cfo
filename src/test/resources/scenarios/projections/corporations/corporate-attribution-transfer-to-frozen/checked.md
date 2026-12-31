# A transfer to a frozen corporation whose new shares a designated person owns

Worked from the law before the engine ran (2026-11-12). ITA s. 74.4(2), (3), 74.5(5), 86 and s. 248(1) "specified
shareholder", read in src/test/resources/law/.

Alex holds 100 common shares of OpCo and 10 preferred shares redeemable for $10. OpCo is frozen on January 1, 2026 (a
CLASSIC freeze, appraised at $100,000): Alex's 100 common are exchanged for preferred shares worth $100,000 (s. 86), and
Sam, Alex's spouse (a designated person, s. 74.5(5)(a)), subscribes for all 100 new common shares. On July 1, 2026 Alex
transfers $50,000 of property to OpCo for the 10 preferred shares' class (no other consideration). OpCo isn't a small
business corporation; nothing is paid on any share. The prescribed rate is 3% all of 2026 and 2027
(`tax/prescribed-rates.json`). Alex and Sam die at the end of 2027.

- Sam owns all 100 of OpCo's new common shares, the issued shares of a class: "not less than 10% of the issued shares of
  any class" (s. 248(1) "specified shareholder"), so a specified shareholder of OpCo in 2026 and 2027 ((a)). That holds
  for both of Alex's transfers to OpCo: the freeze and the July 1 transfer.
- The freeze: outstanding amount $100,000 (s. 74.4(3)(a), the preferred shares excluded consideration). 2026, (d):
  January 2 to December 31, 364 days, $100,000 × 3% × 364/365 = $2,991.78.
- The July 1 transfer: outstanding amount $50,000. 2026, (d): July 2 to December 31, 183 days, $50,000 × 3% × 183/365 =
  $752.05.
- No interest received, no dividends, Sam no split income ((e), (f), (g) nil): deemed interest $2,991.7808 + $752.0548 =
  $3,743.8356, $3,743.84 on line 12100 for 2026 (the amounts aren't rounded before they're added; the first sum here,
  $3,743.83, added the rounded figures, and was corrected after the engine ran); below the basic personal amounts and
  the health premium's $20,000: no tax.
- 2027: $3,000 + $1,500 = $4,500.

Before the fix the engine counted only OpCo's plan classes for the July 1 transfer, which Sam holds none of: no term on
it, $2,991.78 in 2026.

Not checked by hand: 2027's returns (both die that year).
