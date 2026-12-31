# A family trust funded from its contributor's account: s. 75(2) on its foreign income and a capital loss

Worked from the law before the engine ran (2026-11-11). Alex (born January 1, 1955, dies December 31, 2026) holds a
NON_REGISTERED account, $100,000 at a $100,000 adjusted cost base, its total return nil: 3% interest and 2% foreign
income a year, 0.3% of foreign tax withheld (15% of the foreign income), all reinvested. On January 1, 2026 Alex creates
a family trust and gives it the account's holdings; its beneficiaries are Alex (a capital interest, the default) and Sam
(born 2000, a dependant, an adult). Its allocation pays Sam half of what its investments earn (SHARES), the rest kept.
Inflation nil, Ontario. ITA s. 20(11), (12), 69(1)(b)(ii), (c), 75(2), 104(6), (13), (22), (22.1), 126(1), (7), 248(5),
read in src/test/resources/law/.

## The gift (January 1, 2026)

- At its value, $100,000, its cost $100,000 (s. 69(1)(b)(ii), (c)): no gain. Alex is a capital beneficiary, so its
  income, taxable capital gains and allowable capital losses are Alex's while Alex exists and is resident in Canada (s.
  75(2)(a)(i)).

## 2026

- The holdings earn $3,000 of interest and $2,000 of foreign income, $300 of foreign tax withheld; the $4,700 left is
  reinvested. The total return nil, the value falls by the withheld tax (the plan's market): $99,700, its cost base
  $104,700 (s. 54: what the reinvested units cost). All of the year's income is from the property, so Alex's. Of the
  $99,700 the property is $95,000, 950/997: what the trust's income bought isn't it (s. 248(5)).
- The allocation pays Sam half the interest, $1,500, on December 31 (the foreign income is kept, a convention), all of
  it Alex's income (s. 75(2)), its money Sam's, leaving the plan (TRUST_DEPENDANT_ALLOCATION $1,500).
- Sold for it: proceeds $1,500, cost $1,500 x 104,700 / 99,700 = $1,575.23 (1,575.225677...), a $75.23 loss. Of it the
  property's 950/997, $71.68 (71.679...), is a loss from the disposition of the property during Alex's existence: Alex's
  allowable capital loss (s. 75(2), "or allowable capital loss ... of the person"). The rest, $3.55 (3.546...), the
  trust's.
- The foreign income: s. 75(2) makes the trust's income from the property Alex's. No provision deems Alex to have paid
  its foreign tax: s. 104(22.1) deems a beneficiary to have paid it only on income s. 104(22) designates, income
  included "because of paragraph (13)(a) or subsection (14)", which s. 75(2)'s isn't, and s. 126(1) credits tax "paid by
  the taxpayer". Nor can the trust credit it: the income is no longer its own, so its s. 126(1) fraction is nil. The tax
  comes off in computing the income from the property (s. 20(11) past 15%, here nothing; s. 20(12) the rest, claimed: a
  convention, no credit being anyone's), so Alex's income from it is $1,700, on Alex's return as investment income (line
  12100), no foreign tax credit.
- 2026 T3: interest $3,000, all on a slip in Alex's name (other income, box 26: $1,500 paid to Sam, $1,500 kept), s.
  75(2)'s, no income of the trust's; foreign income and tax none of the trust's; capital loss $3.55, a net capital loss
  carried forward ($1.77 allowable). Taxable income nil, tax nil.
- Alex's final return: other income $3,000 (line 13000), investment income $1,700 (line 12100), the $71.68 capital loss
  (Schedule 3 line 17600, "in brackets" on the slip's box 21, T4013), none of it with money.
- The trust's investments at the year's end: $99,700 less the $1,500 sold, $98,200, its tax nil: the heirs' figures
  count $98,200 (familyShares).

Before s. 75(2) reached them, the trust kept the foreign income and its tax (credited in the trust) and the whole $75.23
loss on its T3.

Alex's tax is the personal tax calculator's, not worked here.

The engine agreed with every figure above.

Re-checked 2026-11-13, the slips only (no figure on a return moves): T4013 (Exceptions and limits to income allocations)
has the trust "issue a T3 slip reporting the amount as that of the contributor" and report a revocable trust's losses
"in brackets in the appropriate box on a separate T3 slip". So Alex's slip carries the foreign income s. 75(2) makes
Alex's, $1,700 in box 25 ($2,000 less the $300 s. 20(12) deducts), box 34 nil (s. 104(22.1) deems tax paid only on
income s. 104(22) designates, which s. 75(2)'s isn't); and a second slip in Alex's name holds the $71.68 loss in box 21,
$(71.68), both marked deemedIncomeOfThePerson. The engine agreed.

Re-checked 2026-11-13, the loss: a trust's loss is suspended as a corporation's (s. 40(3.3)(a): "a corporation, trust or
partnership"). The $75.23 loss is on the December 31 sale, and the year's $4,700 reinvested is bought the same day (the
plan's reinvestment comes at the year's end), identical units the trust still owns 30 days after it ((b), (c)): so the
loss is nil (s. 40(3.4)(a)), and stays suspended while the trust keeps the units ((b)(i)). There's no allowable capital
loss from the disposition for s. 75(2) to make Alex's, and the trust has no net capital loss: Alex's final return loses
the $71.68 capital loss and its slip, the T3 its $1.77 carried forward. The rest stands. The engine agreed.
