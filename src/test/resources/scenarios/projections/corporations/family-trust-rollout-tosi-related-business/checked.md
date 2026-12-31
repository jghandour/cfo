# A related business "at any time in the year": a source individual's interest before a rollout

Worked from the law before the engine ran (2026-11-11), but for Ontario's tax on split income (below).
family-trust-rollout-tosi-before's plan with Sam 20 in 2026 (born January 1, 2006): Sam holds 5 of OpCo's 100 common
shares, the trust 95 (Alex and Sam its discretionary beneficiaries), OpCo carries on a business and pays $5,000 of
non-eligible dividends on June 30 and December 31, 2026; on September 30 the trust distributes all its shares to Sam.
ITA s. 120.4(1), (2), (3), s. 117(2), s. 121, read in src/test/resources/law/.

## Who receives each dividend

- June 30: the trust $4,750 (kept), Sam $250. December 31: Sam, all 100 shares, $5,000.

## Split income (s. 120.4(1))

- Each is a taxable dividend on a private corporation's shares, split income ((a)(i)) unless an excluded amount. Sam has
  attained 17 but not 24 before 2026: no excluded shares ((g) is for 24 and older); (e)(i) excludes an amount "not
  derived directly or indirectly from a related business in respect of the individual for the year"; (f) needs arm's
  length capital, which the plan doesn't give.
- "Related business" (c): a business of a corporation "if the following conditions are met at any time in the year": a
  source individual owns shares of it, or property deriving its value from them, worth 10% or more of all its shares.
  Alex, Sam's spouse (a source individual, related by marriage, s. 251(6)(b)), is a discretionary beneficiary of the
  trust to September 29: that interest derives its value from the trust's 95 shares ((c)(i)(B), C = 95% of A). So the
  conditions are met at a time in 2026, and OpCo's business is a related business for Sam for the whole year: both
  dividends are split income, December's too, though by then the trust holds nothing and Alex no interest in OpCo. Read
  on December 31's holders alone (before this commit), December's $5,000 was excluded under (e)(i).
- Split income $250 + $5,000 = $5,250, grossed up 15% (s. 82(1)(b)): $6,037.50.
- Federal tax (s. 120.4(2)): 33% x $6,037.50 = $1,992.375, less the dividend tax credit on it (s. 120.4(3)(a)(ii), s.
  121), 9/13 x $787.50 = $545.1923: $1,447.19. Sam's other tax is nil (s. 117(2) taxes taxable income less split income,
  none here), so the federal tax is $1,447.19.
- Ontario's tax on split income is the personal tax calculator's, checked in its own scenarios; not worked by hand here.

The engine agreed with every figure worked above (Ontario's $1,059.20, Sam's total tax $2,506.39).
