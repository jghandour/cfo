# The corporate attribution rule less a minor child's dividends

corporate-attribution-child with HoldCo paying a $1,000 non-eligible dividend on June 1, 2026 on Kid's preferred shares
(Kid, born July 1, 2008, a dependant: 17, a designated person until June 30). Worked from the law before the engine ran
(2026-11-11): ITA s. 74.4(2)(g), s. 120.4(1) "split income", "excluded amount", read in src/test/resources/law/.

- (g): Kid is a specified individual (s. 120.4(1): an individual, other than a trust, resident in Canada), and the
  dividend is a taxable dividend Kid received on a private corporation's shares: "split income" (a)(i). No "excluded
  amount" reaches it: Kid works in no business ((e)'s excluded business needs Kid actively engaged in it) and holds no
  property inherited from a parent ((a)); the plan has neither. So $1,000 grossed up 15%, $1,150, comes off. Kid files
  no return in the plan; (g) asks only the amount included in their income.
- Deemed interest: (d) $1,000,000 x 3% x 91/365 = $7,479.45, less (f) $2,300, less (g) $1,150: $4,029.45 (was $5,179.45
  without the dividend).
- Alex's 2026 income $2,300 + $4,029.45 = $6,329.45, under the basic personal amounts: no tax.
- The dividend leaves the plan, warned (DEPENDANT_DIVIDENDS).

The engine agreed with every figure above.
