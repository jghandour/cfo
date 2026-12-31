# A frozen holding company worth only its subsidiary's shares

Worked from the law before the engine ran (2026-11-12). ITA s. 74.4(2)(a) and (d), s. 248(1) "specified shareholder", s.
256(1.2)(d), read in src/test/resources/law/.

corporate-attribution-spouse-through-frozen-holdco with OpCo holding $210,000 of cash (no return): Alex transferred
$100,000 of property to OpCo on December 31, 2025 for its 10 preferred shares ($10 redemption value); HoldCo, a small
business corporation, holds all 100 of OpCo's common shares and nothing else; HoldCo was frozen on January 1, 2026 at
$200,000 (Alex's 100 frozen shares), Sam, Alex's spouse, subscribing for its 100 new common shares.

- What HoldCo's shares are worth is the fair market value of what it owns, its OpCo shares: OpCo's $210,000 less the
  preferred's $10, $209,990 (s. 256(1.2)(d) shares by "fair market value"; the plan's values at its opening for 2026).
  Alex's frozen shares take $200,000 first; the 100 new shares $9,990.
- Sam owns OpCo's common indirectly through HoldCo in the part of HoldCo's value her shares are: $9,990 / $209,990,
  4.76%, so 4.76 of OpCo's 100 common, less than 10% of the class, and no other share: not a specified shareholder
  ((a)), so s. 74.4(2) doesn't apply. 2026: no deemed interest. (Read with HoldCo worth nothing, every share alike, as
  the engine did before: half, 50 shares, a specified shareholder, $3,000 of deemed interest.)
- 2027: HoldCo's value at the 2026 year end is again OpCo's common, about $209,990 (nothing earned or paid), against the
  frozen $200,000: under 10%, no deemed interest.

Not checked by hand: 2027's returns (both die that year).
