# Excluded shares lost to a fixed-value class's dilution

Worked from the law before the engine ran (2026-11-12), but for Ontario's tax on split income, worked after (below). ITA
s. 120.4(1) "excluded shares", "related business", "source individual", "excluded amount" (e)(i), (g), s. 120.4(1.1)(c),
s. 120.4(2), (3), s. 82(1)(b), s. 121, s. 251(6)(b), read in src/test/resources/law/.

OpCo carries on a business (not a services business: less than 90% of its business income from services; not a
professional corporation, its `excludedSharesFacts`), earning $1,000,000 a year, with $100,000 in cash at the opening.
Alex (54 in 2026) holds its 100 common shares; Sam (56), his spouse, holds its 100 voting preferred shares, redeemable
for $50,000 in all. Neither works in the business. OpCo pays Sam a $1,000 non-eligible dividend on the preferred shares
on January 2, 2026 and January 2, 2027.

## 2026: excluded shares

- "Excluded shares" (b) asks whether, immediately before the dividend is received, Sam owns shares giving 10% or more of
  the votes and 10% or more of the fair market value of all of OpCo's issued shares. On January 2, 2026 the corporation
  is worth its opening $100,000 and a day's earnings at most ($1,000,000 / 365 = $2,739.73): the preferred shares
  $50,000, at least 48.7% of the value, and 100 of the 200 votes. (a) and (c) hold on OpCo's facts (its own business).
  Sam is 25 or older ((g)), so the dividend is an excluded amount: no split income. (The engine values the plan's first
  year at its opening, $50,000 of $100,000: the same answer.)
- Sam's 2026 tax: $1,150 of taxable dividends, under the basic personal amount: nil.

## 2027: split income

- By January 2, 2027 OpCo has its opening, less the $1,000 dividend, plus 2026's $1,000,000 of business income less its
  tax, which is at most 26.5% of it (the federal 15% and Ontario's 11.5% general rates; the small business rates are
  lower): $265,000. So OpCo is worth at least $100,000 - $1,000 + $1,000,000 - $265,000 = $834,000, and the preferred
  shares, $50,000, are at most 6.0% of the value of its shares (under 10% needs only more than $500,000). The engine
  reads the value at the end of 2026 (docs/model/association.md, In the projection), the day before: the same bound
  holds. (b) fails: Sam's shares give half the votes but under 10% of the value. No excluded shares.
- "Related business" (c): Alex is a source individual in respect of Sam (resident in Canada and related to Sam, his
  spouse, s. 251(6)(b)) and owns shares worth 10% or more of the value of all of OpCo's shares (the common: at least
  $784,000, 94%). So OpCo's business is a related business in respect of Sam for 2027, the dividend derives from it, and
  it isn't excluded ((e)(i)); Sam isn't active ((e)(ii)'s excluded business needs 20 hours a week), and Alex isn't 65 or
  older (s. 120.4(1.1)(c)). Split income: the dividend grossed up 15%, $1,150 (`splitIncome`,
  `splitNonEligibleDividends` $1,000).
- Federal tax on it (s. 120.4(2)): 33% x $1,150 = $379.50 less the dividend tax credit on it (s. 120.4(3)(a)(ii), s.
  121), 9/13 x $150 = $103.85: $275.65.
- Ontario's tax on it (Taxation Act, 2007 s. 12.1(2), ON428 line 61510): the top marginal tax rate (s. 3(1)), the 13.16%
  top bracket with the surtax in it, 13.16% x 1.56 = 20.53%: 20.53% x $1,150 = $236.09, less Ontario's dividend tax
  credit on it, for a year ending after 2026 15.2283% of the gross-up (s. 19.1(a.4)), 15.2283% x $150 = $22.84: $213.26.
  Sam's other Ontario tax is nil and the tax reduction can't reduce the tax on split income (s. 12.1(4)).

Previously the engine gave no split income in 2027: the related business (c) test read the holders valued at the year
before's end, but "excluded shares" (b) still read the association request's opening values (Sam 50%). Fixed in the
commit that adds this scenario: (b)'s votes and value read the same year-end values. Then the engine agreed with every
figure worked above: 2027's split income $1,150, its federal tax $275.65, 2026's none. Ontario's $213.26 was worked by
hand after the engine ran, from s. 12.1(2) and s. 19.1(a.4), and matches. OpCo's net assets at the end of 2026 were
$908,020.55 (read from the engine, within the bound: it decides nothing).

None of these outcomes hangs on a figure only the engine can give: the bound above is the law's rates on the plan's
income.
