# A spouse-funded account given a family trust the owner may take capital from, a loss: s. 75(2), then s. 74.2(1)(b) on the loss alone

Worked from the law before the engine ran (2026-11-11). Alex and Sam (both born January 1, 1970, spouses since 2000,
both dying December 31, 2027); Casey, their child, born January 1, 2015, a dependant. Alex holds a NON_REGISTERED
account, $50,000 at a $45,000 cost base, its total return nil, 5% a year of it interest, reinvested; on January 1, 2026
Sam gives Alex $50,000 for it. On January 1, 2027 Alex creates a family trust and gives it the account's holdings; its
beneficiaries are Alex (a capital interest, the default: s. 75(2)(a)(i)) and Casey, paid half each of what its
investments earn (SHARES). Inflation nil, Ontario. ITA s. 69(1)(b)(ii), (c), 74.1(1), (2), 74.2(1), 74.3(1), 74.5(5),
75(2), 104(6), (13), 248(5), read in src/test/resources/law/.

## 2026

- Sam's $50,000 is property Sam transferred to Alex: half the account's units from January 1 ($100,000, its cost base
  $95,000). Its 5%, $5,000 of interest: Sam's half, $2,500, Sam's (s. 74.1(1)), Alex's $2,500 Alex's. Reinvested, the
  total return nil: the value stays $100,000 (the units' price falls by the interest), the cost base $100,000. The
  interest reinvested is the owner's own (docs/model/spousal-attribution.md): before it Sam's half is $47,500 of the
  $95,000, after it $47,500 of $100,000, 0.475.

## The gift (January 1, 2027)

- At its value, $100,000, its cost $100,000 (s. 69(1)(b)(ii)): no gain or loss. The trust's cost $100,000 (s. 69(1)(c)).
  Alex is a capital beneficiary, so the holdings' income, taxable capital gains and allowable capital losses are Alex's
  while Alex lives, resident (s. 75(2)(a)(i)). Sam funded 0.475 of what Alex gave.

## 2027

- The holdings earn $5,000 of interest, reinvested: value $100,000, cost base $105,000. All of it is income from the
  property; what it buys isn't the property (s. 248(5); the convention docs/model/trusts.md names), so the property is
  $95,000 / $100,000 = 0.95 of the holdings.
- Of the interest, s. 75(2) makes the property's part Alex's: the year's income all from the property, $5,000 (the
  reinvestment comes at the year's end). December 31: Alex and Casey are paid $2,500 each, all of it s. 75(2)'s, on
  slips in Alex's name (T4013); s. 74.3 has nothing left (no income of the trust's from the property).
- Sold for the $5,000: proceeds $5,000, cost $5,000 x 105,000 / 100,000 = $5,250: a $250 loss, the property's 0.95,
  $237.50, a loss from disposing of the property, Alex's (s. 75(2): its allowable capital loss "of the person"), the
  rest, $12.50, the trust's.
- The $5,000 of income isn't Sam's by s. 74.1(1) on Sam's transfer to Alex: Sam's transfer reaches the trust through s.
  74.3(1) (s. 74.5(9)), Alex a designated person in respect of Sam beneficially interested in it, and for s. 74.1 it
  fixes "the income of the designated person ... from the lent or transferred property" as its lesser: (i), what s.
  12(1)(m) includes of Alex's payouts, is nil (all s. 75(2)'s), and so is (ii) (no income of the trust's). So none of it
  is Sam's.
- The $237.50 loss is Alex's from disposing of the property, and 0.475 of the property is what Sam transferred to Alex:
  s. 75(2) deems "any taxable capital gain or allowable capital loss from the disposition of the property" the person's:
  it names the property, and s. 74.2(1)(a)(i) and (ii) reach "the recipient's taxable capital gains [and
  allowable capital losses] ... from dispositions of property ... that is lent or transferred property or property
  substituted therefor" without asking who disposed of it (s. 74.2(2) is for ss. 110.6 to 110.62 and narrows nothing).
  Of the dispositions of Sam's property Alex's losses exceed the gains by $112.8125, so that much is Sam's loss, not
  Alex's (s. 74.2(1)(b); spouses all year, Sam resident).
- T3: other income $5,000, all on a slip in Alex's name (T4013) and deducted, net income nil; capital loss $12.50 of its
  own, the contributors' $237.50 taken out of it (Alex's $124.69 and Sam's $112.81 alike): a net capital loss of $6.25
  allowable carried forward. Tax nil. Investments at the year's end $95,000. The slip: Alex's other income $5,000 (s.
  75(2)'s, no income of the trust's); the losses on none (the contributors' own).
- Alex's T1: other income $5,000, a capital loss of $124.69 (124.6875); Sam's: a capital loss of $112.81 (112.8125).
  Alex's $2,500 comes into the household's cash; Casey's $2,500 leaves the plan (warned TRUST_DEPENDANT_ALLOCATION).

Alex's and Sam's tax are the personal tax calculator's, not worked here.

The engine agreed with every figure above.

Re-checked 2026-11-11: an earlier check gave Sam $2,375 of the interest (s. 74.1(1)), reading s. 75(2) as deeming whose
the income from the property is; s. 74.3(1)(a) fixes that income for s. 74.1, so all $5,000 is Alex's. The loss's split
stands (a second re-check restored it after a first removed it).

Re-checked 2026-11-13, the slips only (no figure on a return moves): the losses are on slips, each "in brackets in the
appropriate box on a separate T3 slip" (T4013, Exceptions and limits to income allocations): Alex's $124.69 and Sam's
$112.81 (s. 74.2(1)(b) makes Sam's what s. 75(2) made Alex's), box 21, each a slip of its own in their name marked
deemedIncomeOfThePerson, Alex's $5,000 slip marked so too. The empty slip in Sam's name the engine wrote before (a loss
alone, then on no slip) is gone. The engine agreed.

Re-checked 2026-11-13, the loss: a trust's loss is suspended as a corporation's (s. 40(3.3)(a): "a corporation, trust or
partnership"). The $250 loss is on the December 31 sale, and the year's $5,000 of interest reinvested is bought the same
day (the plan's reinvestment comes at the year's end), identical units the trust still owns 30 days after it ((b), (c)):
so the loss is nil (s. 40(3.4)(a)), and stays suspended while the trust keeps the units ((b)(i)). There's no allowable
capital loss from the disposition for s. 75(2) to make Alex's, nor for s. 74.2(1)(b) to make Sam's: Alex's $124.69 and
Sam's $112.81 capital losses and their slips go, and the T3 has no net capital loss (its $6.25 carried forward goes).
The rest stands. The engine agreed.
