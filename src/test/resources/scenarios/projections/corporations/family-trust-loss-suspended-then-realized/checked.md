# A family trust's loss suspended by its beneficiary's purchase, realized when he sells: s. 40(3.4), then s. 75(2)

Worked from the law before the engine ran (2026-11-14). Alex (born January 1, 1955, dies December 31, 2028) holds a
NON_REGISTERED account: a bond fund, $100,000 at a $100,000 cost base, earning 5% a year all as interest (reinvested, so
its price stays), and an all-equity ETF (XEQT), $100,000 at a $150,000 cost base, earning nothing. On January 1, 2026 he
creates a family trust, its only beneficiary himself (a capital interest, the default: s. 75(2)(a)(i); paid all of what
its investments earn, EQUAL), and gives it the account's holdings. He holds a second account of XEQT, empty; on January
10, 2027 he buys $10,000 of XEQT into it from his chequing account, and on June 30, 2027 sells all of it. Inflation nil,
Ontario. ITA s. 40(2)(g)(i), (3.3), (3.4), 53(1)(f), 54 "superficial loss", 69(1)(b)(ii), (c), 75(2), 248(5),
251.1(1)(g)(i), (3), (4)(d)(i), read in src/test/resources/law/.

A family trust's deed is discretionary, so no one is "entitled to receive all of the income" (s. 104(4)(a)(iv)(A), s.
73(1.01)(c)(ii)), though it pays Alex all of it each year: it has no alter ego trust's terms, Alex 71 and its only
beneficiary notwithstanding, and the gift is at value below (docs/model/trusts.md, Conventions). Added 2026-11-14 after
the review; no figure changes.

## The gift (January 1, 2026)

- At value (s. 69(1)(b)(ii)): the bond fund at its cost, no gain; XEQT $100,000 for a $150,000 cost, a $50,000 loss. The
  trust acquires the same units that day and owns them at the period's end, January 31 (s. 54 (a), (b)), and is
  affiliated with Alex, its majority-interest beneficiary (s. 251.1(1)(g)(i); a discretionary beneficiary deemed one,
  (4)(d)(i)): the loss is superficial, nil (s. 40(2)(g)(i)), added to the trust's cost of the units (s. 53(1)(f)): its
  XEQT costs $100,000 (s. 69(1)(c)) + $50,000 = $150,000, its bond fund $100,000. Alex's 2026 return has no loss.

## 2026

- The bond fund's interest, $5,000, reinvested (value and cost $105,000). All of it from the property Alex transferred,
  so s. 75(2)'s, Alex's, on a slip in his name (T4013); what it buys isn't that property (s. 248(5), the convention in
  docs/model/trusts.md), so the property's share of the investments falls to 200,000 / 205,000 = 40/41.
- December 31, at the year's end: the $5,000 paid to Alex, sold pro rata out of both holdings (the convention: a sale
  takes the property and the rest by their shares): XEQT $2,439.02 (100,000 / 205,000 of it, 1/41 of its units), the
  bond fund $2,560.98 (no gain, its cost its value).
- The XEQT sale's loss: $2,439.02 - $150,000 / 41 = -$1,219.51. Alex buys $10,000 of XEQT (more units than the trust
  sold, the price unchanged) on January 10, 2027, within the 30 days after (s. 40(3.3)(b)), and owns them at their end,
  January 30, 2027 ((c)), affiliated with the trust. So the trust's whole loss is nil (s. 40(3.4)(a)), suspended; the
  2026 T3 has no capital loss. A trust is a "transferor" (s. 40(3.3)(a): "a corporation, trust or partnership"). T3:
  other income $5,000, all allocated to Alex; tax nil.

## 2027

- June 30: Alex sells all his XEQT ($10,000, its cost: no gain). From just after it a 30-day period begins in which
  neither the trust nor anyone affiliated with it owns the substituted property (Alex's units) or identical property
  acquired after May 30 (the trust's own XEQT was acquired January 1, 2026): s. 40(3.4)(b)(i) deems the $1,219.51 loss
  the trust's then, a capital loss on its 2027 T3.
- s. 75(2)'s closing words: a loss from disposing of the property, at the time it's the trust's ("at the time" (b) deems
  it, the reading in docs/model/trusts.md), Alex alive and resident: the property's share of the sale's day, 40/41,
  Alex's, $1,189.77; the rest, $29.74, the trust's own.
- The bond fund ($102,439.02 at the year's start) earns $5,121.95, 40/41 of it the property's, $4,997.03, Alex's (s.
  75(2)), $124.93 the trust's, paid to Alex. After the reinvestment the property's share is 40/41 x 200,000 /
  205,121.95 = 0.951249. December 31's payout is sold out of both holdings: XEQT $2,436.12 of $97,560.98, cost
  $3,654.19, a $1,218.06 loss realized (no one acquires XEQT in the 30 days either side): 0.951249 of it Alex's,
  $1,158.68, the trust's $59.38.
- T3: other income $5,121.95, allocated to Alex on two slips ($4,997.03 marked deemedIncomeOfThePerson, $124.93 not);
  Alex's capital losses, $1,189.77 + $1,158.68 = $2,348.45, on a separate slip in his name, box 21 in brackets (T4013),
  his Schedule 3's; the trust's own $29.74 + $59.38 = $89.12 of capital loss, a $44.56 net capital loss carried forward.
  Tax nil.

The tax on Alex's returns is the personal tax calculator's, not worked here; 2028 (his death) isn't worked.

The engine then ran and agreed with every figure above but one, corrected after it ran: the check first placed the
payouts' sale before December 31's interest (a payout of $4,999.66, the last day's interest earned on the bond fund
left), where the plan sells for its payouts at the year's end, after the year's growth (TrustInvestments.paidOut). The
law's steps above are unchanged by it; the figures above are the year-end sale's.

2026-11-15, slips at the cent: the figure that moved, net capital losses $1,174.22 to $1,174.23: the gain on Schedule
3's line 17600 is taken at the cent (half up) before the loss is applied to it. Each payer's slip is taken at the cent
as the payer reports it (HouseholdTax), so a figure that sums slips is the sum of their cents; no other figure moved by
more than a cent.

2026-11-15, a trust's payouts at the cent: the figures that moved, 2028's payout $5,243.76 to $5,243.75 (Alex's cash and
estate a cent less, the trust's investments $200,000.00 to $200,000.01) and Alex's 2028 capital loss from the trust
$1,126.39 to $1,126.40 (net capital loss deduction $1,737.42 to $1,737.43). The bond fund's 2028 interest is
$5,243.757432, paid with every digit; it is now paid to the cent, rounded down so no payout passes the income (s.
104(6)(b)): $5,243.75, the $0.007432 kept, so the year end's sale for the payout is that much smaller, and the loss on
the trust's XEQT crosses a half cent with it. The trust's balance is paid at the cent (TrustYears, the commit before):
with it unrounded, the fraction of a cent of tax on what the trust kept in 2027 was paid on March 30, 2028, splitting
the year's growth there and moving $23.62 of 2028's interest from the s. 75(2) slip to the trust's own; the law has no
payment that day, so 2028's slips stay $4,988.12 (s. 75(2)'s) and $255.64.
