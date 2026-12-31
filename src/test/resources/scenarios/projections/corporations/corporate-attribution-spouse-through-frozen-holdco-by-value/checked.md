# A spouse's part of a frozen holding company by value: no specified shareholder

Worked from the law before the engine ran (2026-11-12). ITA s. 74.4(2), s. 248(1) "specified shareholder" (a), (b), (c),
s. 256(1.2)(d), read in src/test/resources/law/.

As corporate-attribution-spouse-through-frozen-holdco, but HoldCo opens with $150,000 in its chequing account (no
return). Alex transferred $100,000 of property to OpCo on December 31, 2025 for its 10 preferred shares; HoldCo holds
all 100 of OpCo's common; HoldCo was frozen on January 1, 2026 (CLASSIC, appraised at $200,000): Alex's 100 common
exchanged for the frozen shares, Sam, Alex's spouse (a designated person, s. 74.5(5)(a)), subscribing for its 100 new
common shares. HoldCo is a small business corporation, OpCo isn't. Nothing is paid on any share. Prescribed rate 3%.

- Sam owns no OpCo share herself. Through HoldCo she owns OpCo's common in the part the fair market value of her HoldCo
  shares is of all of HoldCo's issued shares (s. 256(1.2)(d); the definition's own look-throughs, (b) and (c), weigh by
  value: docs/model/corporate-attribution.md).
- 2026, the opening's values (the plan's first year): HoldCo is worth its $150,000; the frozen shares take it first, up
  to their $200,000, so all $150,000; the new shares, sharing the rest, nil. Sam's part nil: she owns no OpCo share,
  directly or indirectly, so isn't a specified shareholder of OpCo, and s. 74.4(2)(c) isn't met: no deemed interest. (By
  count her part would be 100 of 200 shares, a half: 50 of OpCo's 100 common, and $100,000 × 3% = $3,000 deemed.)
- 2027, the values at December 31, 2026: HoldCo's $150,000 earns nothing and pays nothing, so it's still worth $150,000,
  below the frozen shares' $200,000 (a CLASSIC freeze redeems nothing): Sam's part nil, no deemed interest.

Not checked by hand: 2027's returns (both die that year: the deemed dispositions of the HoldCo shares).
