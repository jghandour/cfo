# The corporate attribution rule less a minor child's part of the funding dividends

Alex transfers $1,000,000 of property to HoldCo on March 31, 2026 for 30 common shares; Kid (born January 1, 2012, a
dependant: 14, a designated person all year) holds the other 10 common. HoldCo isn't a small business corporation (cash
only). The household's $3,000 of living on June 1 is drawn as non-eligible dividends from HoldCo. Worked from the law
before the engine ran (2026-11-11), but for Alex's tax on it (the personal tax calculator's, read after): ITA s.
74.4(2), s. 120.4(1) "split income", OBCA s. 22(6), read in src/test/resources/law/.

## The dividends

- A dividend declared on the common shares is paid on each of them alike (OBCA s. 22(6)): Alex's 30 receive three
  quarters, Kid's 10 a quarter. HoldCo declares $3,000 x 40/30 = $4,000 on June 1: $3,000 to Alex, $1,000 to Kid,
  non-eligible (no GRIP).
- Kid's part leaves the plan, warned (DEPENDANT_DIVIDENDS).

## The deemed interest (s. 74.4(2))

- (a): Kid is a designated person (Alex's child, under 18) holding 25% of the common shares, a specified shareholder
  read without (a) and (d) of the definition; (b), (c) hold.
- (d): $1,000,000 x 3% x 275/365 (April 1 to December 31) = $22,602.74.
- (f): Alex's dividend on the shares received for the transfer, $3,000 grossed up 15%: $3,450.
- (g): Kid is a specified individual (resident, an individual, not a trust), and the $1,000 is a taxable dividend
  received on a private corporation's shares, split income ((a)(i)); no excluded amount reaches it (Kid works in no
  business and holds no inherited property). $1,000 grossed up 15%, $1,150, comes off. Kid files no return in the plan;
  (g) asks only the amount included in their income.
- Deemed interest: $22,602.74 - $3,450 - $1,150 = $18,002.74 (without (g)'s part, $19,152.74).
- Alex's 2026 net income: $3,450 + $18,002.74 = $21,452.74.
- Alex's 2026 tax, read after the engine ran: $87.16, Ontario's health premium (6% of $21,452.74 - $20,000); the federal
  and Ontario basic tax nil after the credits.

The engine agreed with every figure above worked before it ran. 2027 (the funding again, with 2026's tax, and Alex's
death on December 31) is the engine's, recorded after.
