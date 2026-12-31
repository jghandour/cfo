# A family trust funded from Alex's account that Alex also contributes to, Sam its beneficiary: s. 74.3(1)(a)'s one lesser

Worked from the law before the engine ran (2026-11-11). The first draft had OpCo's dividend on December 31, where what
the trust kept of it earned a day's interest with the holdings' last day, which made the trust's income from the
property a fraction of a dollar from 5% (the reinvested income isn't the property: docs/model/trusts.md, Conventions);
the dividend was moved to January 1 so that it's exactly 5%, and the figures below re-worked before the second run.

Alex and Sam (both born January 1, 1970, spouses since 2000, both dying December 31, 2027). On January 1, 2026 a family
trust is created: Sam its only beneficiary (Alex none, so s. 75(2) doesn't reach the property), paid 80% of its income
(SHARES 0.8), the rest kept. Alex gives it $100 and someone outside the plan $100 more (GIFT), with which it subscribes
for all of OpCo's common shares; and Alex gives it the holdings of a NON_REGISTERED account, $100,000 at a $100,000 cost
base, earning 5% a year, all interest. OpCo, which carries on no business, pays the trust a $10,000 non-eligible
dividend on January 1, 2026. Inflation nil, Ontario. ITA s. 69(1)(b)(ii), (c), 74.1(1), 74.3(1)(a), 74.5(5), (13),
104(6), (13), (19), read in src/test/resources/law/.

## The gift (January 1, 2026)

- At its value, $100,000, its cost $100,000 (s. 69(1)(b)(ii)): no gain. The trust's cost $100,000 (s. 69(1)(c)).
- Alex has transferred property to a trust in which Sam, a designated person in respect of Alex (s. 74.5(5)(a)), is
  beneficially interested: the $100 (and the half of OpCo's shares it bought, substituted for it) and the account's
  holdings. s. 74.3(1)(a) is one rule over all of it: "the income of the designated person ... from the lent or
  transferred property" is one lesser, of (i) "the amount in respect of the trust that was included by virtue of
  paragraph 12(1)(m)" in Sam's income, all of it, and (ii) Sam's share of the trust's income from all the property Alex
  transferred.

## 2026

- The dividend, January 1: $10,000, the shares half Alex's property ($100 of the $200 that bought them), so $5,000 of it
  income from the property. 80% paid to Sam that day, $8,000 (designated, s. 104(19); not split income, OpCo has no
  business); the $2,000 kept is invested with the holdings, no property of Alex's: the holdings are 100,000 / 102,000 of
  the investments.
- The investments earn 5% of $102,000: $5,100 of interest, $5,000 of it from the holdings. December 31, 80% paid to Sam:
  $4,080; kept $1,020.
- (i): $8,000 + $4,080 = $12,080. (ii): ($5,000 + $5,000) x 12,080 / 12,080 (Sam alone is designated) = $10,000. The
  lesser, $10,000, is Sam's income from Alex's property, Alex's by s. 74.1(1) (spouses all year, Alex resident).
- Weighed apart, each property's payouts against its own income: $5,000 of the dividends and $4,080 of the interest,
  $9,080. The one lesser is $920 more.
- Which of Sam's income it is the law doesn't say: the calculator's reading, each of the year's amounts its share
  ($10,000 of $12,080, docs/model/spousal-attribution.md): of the dividends $6,622.52 Alex's, of the interest $3,377.48;
  Sam keeps $1,377.48 and $702.52.
- T3 slips: Alex's (T4013: "as that of the transferor") $6,622.52 of non-eligible dividends (actual) and $3,377.48 of
  other income; Sam's $1,377.48 and $702.52. Total income $15,100 ($10,000 actual dividends, $5,100 interest), $12,080
  deducted (s. 104(6)); its tax on what it keeps the T3 calculator's.

The engine agreed with every figure above. 2027 (no dividend: Sam's $4,075.68 of the investments' interest all Alex's,
the holdings' share of the trust's income more than it) is a regression, not worked here. Alex's and Sam's tax are the
personal tax calculator's.

2026-11-15, slips at the cent: the figure that moved, taxable dividends $7,615.89 to $7,615.90: the grossed-up dividends
are worked from the slips' actual dividends at the cent, whose sum is a cent above that of the unrounded. Each payer's
slip is taken at the cent as the payer reports it (HouseholdTax), so a figure that sums slips is the sum of their cents;
no other figure moved by more than a cent.

2026-11-15, a trust's payouts at the cent: the figures that moved, 2027's payout to Sam $4,075.68 to $4,075.67 (the
trust keeping $1,018.93 where it kept $1,018.92, its tax a cent more) and the household's balances a cent less. The
holdings' 2027 interest is $5,094.595594; the trust paid Sam 80% of it with every digit ($4,075.676475, $4,075.68 on the
slip). Its payout of income is now paid to the cent, rounded down so it can't pass the income (s. 104(6)(b)): 80% of
$5,094.59, $4,075.67, the fraction kept.

2026-11-15, the designations at the cent (s. 104(19)(a)(i): each type a beneficiary's for the year, rounded down; the
rest paid undesignated, box 26, s. 104(13)(a)), the trust's T3 and the household's T1 alike: Alex's 2026 non-eligible
dividends from the trust, $6,622.51 and a fraction past half a cent, are designated $6,622.51 (box 23, was $6,622.52
half up), the fraction in box 26 with the interest: other income $3,377.49 (was $3,377.48); box 32 and the T1's taxable
dividends 1.15 x $6,622.51 = $7,615.89 (was $7,615.90). The trust's own figures and every tax are unchanged.
