# An alter ego trust set up during the plan

Worked from the law before the engine ran (2026-11-11). alter-ego-trust-settlor-death's plan (Alex, born January 1,
1955, OpCo's 100 common shares at a $100 cost, OpCo's $60,000 of cash earning nothing, no business; Alex dies December
31, 2027), but Alex creates the alter ego trust during the plan, on July 1, 2026 (aged 71), transferring it the shares
that day, and OpCo pays a $1,000 non-eligible dividend on its common shares on March 31 and September 30, 2026. ITA s.
73(1.01), (1.02), 104(4)(a), (6), (13), (19), 248(1) "alter ego trust", read in src/test/resources/law/.

## The transfer (July 1, 2026)

- An alter ego trust ("created after 1999 by a taxpayer who had attained 65 years of age at the time it was created",
  Alex alone entitled to its income and its capital before the death, s. 73(1.02)(b)(i)): Alex's shares pass at their
  cost amount, $100 (s. 73(1.01)(c)(ii)), no gain on Alex's return; the trust's cost $100. Before the day they're
  Alex's: the plan's holders are Alex's until then, the trust's from it.

## The dividends

- March 31: Alex holds the shares, so the $1,000 is Alex's own taxable dividend (s. 82(1)), on the T1, not the trust's.
- September 30: the trust holds them: its $1,000 dividend, all paid to Alex (its only income beneficiary, EQUAL),
  deducted (s. 104(6)), designated a taxable dividend in Alex's hands (s. 104(19)), on Alex's T1 through s. 104(13). The
  2026 T3: $1,000 of actual dividends, $1,000 allocated, nil net income and tax. (With the trust holding the shares from
  the plan's start, as before this commit, it received both: $2,000 on its 2026 T3.)
- TOSI: OpCo carries on no business, so none of it is from a related business ((e)(i)): no split income.

## The death (December 31, 2027; s. 104(4)(a))

- OpCo's cash is $60,000 less the $2,000 paid: $58,000, all to the common. The trust's deemed disposition at the end of
  the day: $58,000 less the $100 cost, a $57,900 capital gain, $28,950 taxable; nothing paid out of it.
- 2027 T3: federal 33% x $28,950 = $9,553.50 (s. 122(1)(a)); minimum tax lifted for the year of the death (s.
  127.55(e)); Ontario 20.53% x $28,950 = $5,943.435, $5,943.44; total $15,496.94.
- The shares are the trust's: no disposition of them on Alex's final return, no probate; at the last death they count in
  the heirs' figures as the family's, less the T3 tax still owed: $58,000 - $15,496.94 = $42,503.06.

The engine agreed with every figure above (Alex's 2026 T1: $2,300 of taxable dividends, both, no split income).
