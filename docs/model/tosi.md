# Tax on split income: exclusions

## Scope

- Covered: a specified individual's taxation year of taxable dividends from private corporations
  (`POST /api/v1/personal/tosi`, the `personal-tosi` tool; no page) — whether each dividend is an excluded amount, which
  exclusion applies, and the split income taxed on Form T1206 (ITA s. 120.4(1) "split income" (a)(i), (2)). No CRA form
  shows the exclusions, so they are named after the provisions.
- Not covered: docs/model/README.md, Scope.

## Sources

- Income Tax Act ss. 120.4(1), (1.1), 251(2) (`src/test/resources/law/`).
- Prescribed rates by quarter: `reference/tax/prescribed-rates.json` (for the safe harbour capital return).

## How it works

- "Attained the age of n years before the year" means the birthday is before January 1 of the year. If the individual is
  not a specified individual (not resident in Canada at year-end or immediately before death in the year, or under 17
  without a parent resident in Canada at any time in the year), there is no split income (`specifiedIndividual` false).
- Age 17+ before the year: a dividend is excluded if not derived from a related business — none of the payer or
  corporations it holds (directly or indirectly) carrying on a business has a source individual (related resident under
  s. 251(2)) actively engaged on a regular basis ((a)(ii)) or the source individuals together owning at least 10% of its
  value, directly or through holding corporations at any time in the year ((c): 0.1A ≤ B + C, traced on January 1 and
  each dated holding boundary) ((e)(i)); or if the individual is actively engaged in each related business among them
  (20 hours/week, s. 120.4(1.1)(a), this year or any five prior years — evaluated per business, not just the payer)
  ((e)(ii), "excluded business").
- Age 24+ before the year: excluded on excluded shares ((g)(i)) — at least 10% of votes and value of a non-professional
  corporation that earned less than 90% of its business income from services and earns all or substantially all of its
  income from its own business. Votes and value are computed exactly from `shareholdings` (immediately before the
  dividend) when provided, else from `votes` and `value`. The 90% services test uses the last taxation year ending
  before the dividend date (or the year including it if none), else the `servicesIncome` finding; (c)'s income from its
  own business is that taxation year's `ownBusinessIncome` where it gives one, else the corporation's.
- Spousal rollover of exclusions: otherwise excluded if it would be excluded for the spouse or common-law partner who
  attained 64 before the year ((1.1)(c)(i)), or for a spouse who died, in their last year ((1.1)(c)(ii)): the spouse
  dying in the year, for the year, and the deceased spouse given, for theirs. A spouse's union is given by its days
  where it began or ended in the year (`unionStartDate`, `unionEndDate`), with every other spouse or common-law partner
  of the year (`otherSpouses`), and each dividend's day decides whose it is.
- Under 24 before the year: excluded on shares acquired on a parent's death, or anyone's death for a full-time student
  or person eligible for the disability tax credit ((a)). From 17, where a dividend on inherited shares would be split
  income without (1.1)(b), the deceased's five years in a business make it the individual's excluded business, for all
  their dividends derived from it ((ii)), and the deceased's age 24 is theirs for paragraph (g) on the inherited shares
  ((iii)).
- Partial exclusions (returns): amounts not wholly excluded are excluded up to: for ages 17–23, the safe harbour capital
  return ((f)(i): highest quarterly prescribed rate of the year × sum of `contribution × days / days in year` across all
  contributions supporting related businesses) and the given reasonable return on arm's-length capital ((f)(ii)); for
  age 24+ (or deemed 24 on inherited shares), the given reasonable return ((g)(ii)); then the 64+ or deceased spouse's
  returns on their own holdings ((1.1)(c)). Reasonable returns ((f)(ii), (g)(ii)) are caller-supplied judgments.
- "A business carried on by ... a corporation" has no "active" qualifier: s. 248(1), s. 125(7), and s. 129(4)(a)(i)
  treat investing as a business a corporation can carry on.

## Readings

- Multi-business dividends: paragraph (e) excludes an amount "to the extent" it is not derived from a related business
  or is from an excluded business, so each `derivedFrom` part is tested independently (including on the spouse's facts);
  the dividend's reported exclusion is the first applicable one in `TosiResponse.Exclusion` order.
- A spouse dying in the year ((1.1)(c)(ii)): an amount is excluded if it "would have been an excluded amount in respect
  of an individual who was, immediately before their death, the specified individual's spouse or common-law partner, if
  the amount were included in computing the spouse or common-law partner's income for their last taxation year". The
  spouse's last taxation year is the calendar year of the death (s. 249(1)(c)), so in that year it reaches every amount,
  received before the death or after it (trust payouts too), and asks no age; their facts are those of that year, the 20
  hours of (1.1)(a) averaged over "the portion of the year in which the business operates", the weeks after the death at
  nil (30 hours a week to May 1, in a business operating all year, averages about 10: their excluded business then rests
  on five prior years). The engine reads it for the request's spouse whose `deathDate` is in the year as for the
  deceased spouse given. Not taken: (c)(ii) only for a spouse who died before the year, or only for amounts received
  after the death; the words name no time but the death and no year but the last. (1.1)(b), by contrast, reaches only
  property acquired as a consequence of a death.
- (1.1)(c)(i), when the other person must be the spouse: the time the amount is received. The provision names no time,
  and where the section means "at any time in the year" or "at the end of the year" it says so. (1.1)(e) deems the two
  "not to be related", and leaves "spouse" alone: a married spouse living separate and apart is still a spouse until a
  divorce. A common-law partner stops being one from the first day apart once they have lived apart 90 days (s. 248(1)
  "common-law partner": the period "includes the particular time"). So with a spouse of 64 divorced April 30, a dividend
  of June 1 is split income and one of February 1 excluded; divorced October 31, both excluded; a common-law partner
  separated for good in February, a June dividend is split income. The same timing gives (c)(ii)'s "immediately before
  their death": a union ended before the death reaches none of the amounts. Not taken: the spouse at the end of the
  year, or at any time in it, which the words don't say, and a separation ending a marriage for (c)(i) through (1.1)(e).
- Related business (c), the source individuals together: "0.1A ≤ B + C", B "the total fair market value of property
  described in clause (i)(A)", the shares owned by "a source individual": every source individual's shares, and C every
  source individual's share-derived property, added and tested against 10% of A (a sibling's 6% and a parent's 6% make
  12%: a related business). Not taken: each source individual tested alone, which the total in B doesn't allow.
- Excluded shares (b), nil totals: shares that "give the holders thereof 10% or more of the votes that could be cast"
  and "have a fair market value of 10% or more of the fair market value of all of the issued and outstanding shares" set
  a threshold, not a quotient: where no vote can be cast, or every share is worth nil, nil is 10% or more of nil and the
  test is met, only where the request states the values: given as `shareholdings`, every class's
  `fairMarketValuePerShare` is required (refused on
  `individual.holdings[h].shareholdings.shareClasses[k].fairMarketValuePerShare`, and the spouses' holdings alike), so a
  value left out never lands in the nil case. Not taken: an undefined share read as unmet, which the words, comparing
  amounts, don't ask; a value left out read as nil.
- Non-specified-individual spouse: a 64+ or deceased spouse who is not a specified individual (e.g., non-resident at
  year-end) has no related business, so every amount would be excluded for them ((e)(i)) and therefore for the
  individual under (1.1)(c) (matching Finance's December 2017 notes and alignment with pension splitting).
- Deceased source individual or parent: "resident in Canada at any time in the year" excludes someone who died before
  the year, so a spouse who died in an earlier year is no longer a source individual or resident parent.
- Return allocation order: returns are set to maximize total excluded amounts (Conventions, How the returns are set),
  each return its own amount: a reasonable return of each paragraph on its corporation's dividends, the safe harbour on
  any (an heir aged 17–23 deemed 24 for (g) on inherited shares can use both (g)(ii) and (f)(ii)).
- Single annual safe harbour cap: (f)(i) defines one annual cap per specified individual across all related businesses
  supported, not per business (whereas excluded business stays per business).
- Excluded shares (c), income derived from another's business: a corporation holding shares of another plan corporation
  carrying on a business in the year, or receiving its dividends as an income beneficiary of a trust holding them (s.
  104(19), those the trust's payouts may reach), has income derived from that business, as where its excluded shares
  facts are given. A payout to a corporation is no one's split income: a corporation is no specified individual. The
  owner's decision: through a trust as for a direct holding, read from the plan's structure (`DefaultTosi`'s
  `holdsABusiness`: the trusts' payouts it may receive, docs/model/trusts.md, Decisions, 3), since s. 104(19) makes the
  payout a taxable dividend on the trust's share, derived from the payer's business as a holder's dividend is. The
  alternatives were a field the planner sets for the corporation, which would leave the plan's own trust payouts to be
  remembered by hand, or direct holdings alone, a payout through a trust taken as derived from no business, which
  "directly or indirectly" doesn't allow.
- Investing as a business: a corporation whose investing is a business carries on a business for TOSI even with nil
  business income; its investment income remains property income (0% services) for the excluded shares 90% test.
- Property acquired on a death ((1.1)(b)), when it applies: "if an amount would — if this section were read without
  reference to this paragraph — be split income ... in respect of a property" so acquired: the year's dividends worked
  with the section's other exclusions and returns, the returns set as the convention has them (Conventions, The returns
  against the dividends, in the pass without the paragraph). Where none would be split income (nothing paid on the
  inherited shares, or all of it excluded otherwise), (b) doesn't apply, none of (i) to (iii) with it: an heir of 21
  whose $4,000 on shares inherited from an aunt is wholly a reasonable return on arm's length capital ((f)(ii)) isn't
  deemed 24 by (iii), and the dividend is reported under (f)(ii), not as on excluded shares. The property is the payer's
  shares inherited from one deceased: (iii)'s "in respect of that property" reaches every dividend on them once one of
  their amounts would be split income. Not taken: (b) applied to inherited property whatever its amounts.
- Property acquired on a death, (ii)'s reach: the deceased's engagement is deemed the individual's "for the purposes of
  this subparagraph and the definition excluded business", without (i)'s and (iii)'s "in respect of the property": the
  business is the individual's excluded business for every amount derived from it that year, a dividend on their own
  shares among them (an heir with no hours paid $6,000 on inherited shares and $6,000 on their own: nil split income).
  Not taken: the deeming confined to the inherited property's amounts.
- Property acquired on a death, (ii)'s five years: "throughout five previous taxation years" are previous to the
  amount's year and need not be consecutive; the deceased's year of death counts where it's before the amount's year, by
  (1.1)(a)'s average over the part of the year the business operates, the weeks after the death at none. The request's
  `inheritedFrom` gives the deceased's facts as of that year: the years before it, and that year's hours. Not taken: the
  deceased's years counted only to the year before the death.
- Excluded shares (a)(i) and (c), the taxation year: "the last taxation year of the corporation that ends at or before
  that time": a year ending on the day the dividend is received hasn't ended at that time, so the year before is tested;
  (c) reads "the relevant taxation year in subparagraph (a)(i)", the same year, for each dividend. Not taken: a year
  ending that day as ended, and one finding for (c) whatever the dividend's day.
- Heir's deemed age: (1.1)(b)(iii)'s "had attained the age of 24 years before the year" requires an age reached in life.

## Conventions

- Without `derivedFrom`, a dividend is treated as derived wholly from every business of the payer and corporations it
  holds (directly or indirectly); upstream/supply-chain businesses under (1.1)(d)(i)(A) are given via `derivedFrom`.
- How the returns are set: each person's returns are amounts, each reaching some of the dividends: the individual's
  reasonable return of each paragraph ((g)(ii), (f)(ii)) on the dividends of the corporation it's given for (the (g)(ii)
  of an heir deemed 24 on the inherited shares' only), their safe harbour capital return on any; a spouse's of 64 or
  more ((1.1)(c)(i)) the same on their own facts, on the dividends received while the union holds; the deceased spouse's
  ((1.1)(c)(ii)) on any. A spouse is one person with one year's returns, however many of (1.1)(c)'s paragraphs or unions
  reach them: a spouse of 64 dying in the year, whom (c)(i) and (c)(ii) both read "for the year" that is their last, has
  each return once, on any amount, reported under (c)(i) where the union holds and (c)(ii) after (Sam's $6,000
  reasonable return and Alex's two $5,000 dividends, one before Sam's death and one after: $6,000 excluded, not
  $10,000). What's left of the dividends after the wholly excluded parts is taken in a fixed order (the day received,
  any day first, then the payer's id, then the amount, then the rest of the dividend's facts), each dividend taking the
  most the returns can exclude of it while those before it keep theirs, a return already set on an earlier one moved to
  another dividend it reaches where that frees it. That excludes the most in total (the most the returns can cover,
  whatever the order), and each dividend's part follows from the fixed order, never the request's. A dividend's reported
  exclusion is the first in `TosiResponse.Exclusion` order among the wholly excluding ones and the returns that some
  setting giving every dividend the same part puts on it. Not taken: the returns spent on the dividends in the request's
  order, which can leave split income the returns could have covered (a $1,000 reasonable return of Alex's and one of
  his spouse of 64's, reaching only the dividend received before their divorce: set on that dividend first, Alex's
  leaves the later one split income); and each dividend's part in proportion, as even-handed but with no easier rule to
  follow.
- The returns against the dividends: the safe harbour capital return is one amount for the individual's year, across
  every related business their contributions support ((f)(i): one figure "of a specified individual for a taxation
  year"), and nothing in "to the extent" assigns a return to particular amounts. The total split income taxed under (2)
  is the same however a return is set against the dividends, so the engine sets it for the most excluded (Readings,
  Return allocation order). The assignment would matter only to s. 120.4(3)'s D, the s. 121 and s. 126 credits "in
  respect of an amount included in computing the individual's split income": this calculator works neither (2) nor (3).
  The tax on split income, federal and Ontario's, and (3)'s floor are worked by the personal tax calculator
  (docs/model/personal-tax.md, Split income), which takes the split dividends by type (`splitEligibleDividends`,
  `splitNonEligibleDividends`), as (3)'s s. 121 part needs; the plan sends each of its dividends wholly split income or
  wholly excluded, so no return is ever set against part of one, and a caller of this calculator with a dividend partly
  excluded gives the personal tax calculator the split part of that dividend's type.
- The returns against the dividends, testing (1.1)(b)'s condition (the section read without the paragraph): the returns
  are set as above with the amounts of the property tested last, so they take the least the returns can leave on them
  (what the returns exclude of all the dividends, less the most they can exclude of the others); (b) applies to it where
  any of its amounts is then split income. Each property is tested last in turn, so the order the dividends are given in
  doesn't decide it. (b) only adds exclusions ((ii)'s excluded business, (iii)'s age for paragraph (g)), so the set that
  lets it apply wherever the returns can't cover everything excludes the most: Alex, 40, a $9,000 (g)(ii) return on a
  professional corporation's related business, $8,000 on his own shares and $5,000 on shares inherited from a parent
  with six previous years in the business: $4,000 left on the inherited amount, (b)(ii) makes the business his excluded
  business, both dividends excluded and split income nil. Not taken: the returns on the inherited amounts first, which
  leaves an amount they could cover never split income, so (b) never applies while a return is spent on it and $4,000
  stays split income there; the Act sets the return's amount, not the amounts it's on, and the convention for the most
  excluded is the request's.
- A dividend's `excluded` is true where all of it is an excluded amount by an exclusion that applies, so false with
  `exclusion` null: a dividend of nil no exclusion reaches is not excluded (the coordinator's ruling, presentation:
  nothing of it is an excluded amount, because no exclusion applies). Not taken: true for every dividend with nothing
  left as split income, which reported a nil dividend excluded with no exclusion.
- A holding corporation's other assets and liabilities are ignored; its share value is taken as its holdings' in
  proportion for related business (c).

## Rounding

- Following docs/model/conventions.md, A form's precision, returns, per-business parts, and remainders are worked
  unrounded (dividing the safe harbour sum by the year's days once); each dividend's excluded amount is written at the
  cent, half up, and split income is the remainder so excluded + split equals the dividend.

## In the projection

- `planning.shareholder.DefaultTosi` pre-evaluates TOSI per corporation, taxpayer, and year on December 31 holders (with
  a holder dying that day still holding immediately before dividends, while association's period from death day uses the
  heir/estate; docs/model/association.md), splitting years at holder changes such as trust rollouts (`TosiFree.parts`,
  docs/model/trusts.md). Related-business (c) still sees all dated parts of the year ("at any time in the year").
- From year 2, corporations with fixed-value classes or active freezes are decided per year (`FrozenTosi`) using prior
  year-end share values (`YearEndValues`, docs/model/corporations.md) so dilution can flip excluded-shares status.
- Dividends carry no `derivedFrom` (a year is TOSI-free or not as a whole).
- A corporation with neither business income nor `specifiedInvestmentBusiness` only invests (does not carry on a
  business).
- A holder marked *Active* works 20 hours/week in each plan year not given in `hoursWorked` while the business runs (and
  in each corporation held beneath it); before the plan, an active first-year holding stands for 20 hours/week from age
  18 while the business ran (starting from business income's start if pre-plan, or age 18 if starting in year 1 or an
  SIB; none if starting later).
- Without `excludedSharesFacts`, a holder's shares are taken as 100% of votes and value of a qualifying corporation;
  when provided, `servicesIncome` is used directly rather than taxation-year figures.
- Anyone without periods abroad (including dependants) is resident throughout; a minor whose parents are not in the plan
  has a resident parent, while one whose named plan parents have all died has none (`noParentResidentInCanada`, since
  the plan models no guardian).
- No reasonable return, contribution, student, or disability facts are modelled in the plan.
- A spouse or common-law partner living separate and apart from the person at a year's end (the two's latest union
  separated by then: the plan's separations are breakdowns) is left out of their source individuals for that year
  ((1.1)(e)); the spouse's relatives stay, related by marriage until a divorce (s. 251(6)(b)), as the association's
  `relatedIndividuals` have them: an oddity of the text, built as written.
- The spouses sent are every union of the year's partner (`LifeEvents.spouseDays`): a marriage until its divorce,
  separated or not, a common-law partnership until its separation, both alive in the year, the latest union's partner as
  `spouse` and the rest as `otherSpouses`, each with the union's days where in the year. A reconciliation continues the
  union, from the first's start to its own end, only where the two were never apart as spouses: a marriage again by the
  divorce's day, common-law partners together again before 90 days apart (s. 248(1) "common-law partner": the deeming
  holds unless "living separate and apart ... for a period of at least 90 days"); after a divorce or 90 days apart the
  new union is its own, from its own day (the plan's: for common-law partners, 12 months together again or a child), the
  same person sent once for each union, as `spouse` and among `otherSpouses`, and the calculator reads their returns
  once, on the amounts any of their unions reaches. A year is split into parts at each union's start or end as at a
  change of holders (`TosiFree`'s parts, `FrozenTosi`'s too), each nominal dividend received (`receivedOn`) on its
  part's last day, so a dividend before a divorce takes the spouse's exclusion and one after doesn't. A trust's payouts
  the same, by the payout's own day: their part's last day is the day received, the trust's holders still January 1's
  (it receives its dividends before a rollout in the year).
- A spouse dying in the year (on December 31, the plan's day of death) is sent as the spouse with that day; one who died
  in an earlier year as the deceased spouse.
- `TosiRequestsChecks` validates every request generated across test plans against endpoint validation and plan facts.

## Verification

- Meets docs/model/README.md, How each calculator is verified (`coverage + PIT`, outside-in audited, caller-wired).
- Published examples (`TosiPublishedExamplesTest`, `src/test/resources/published/tosi/`): CRA's guidance for adults (26
  cases; Examples 2, 5B, 7's Parent, and 9 are outside covered scope), CRA's excluded-shares gross business income tests
  (8 cases), and Finance's technical backgrounder (8 cases).
- Its own suite, without Spring (`TosiTestUtils`): each rule worked from its provision (`TosiCalculatorTest`), the
  edges, the constraints, validator refusals, and the normalizer (`TosiRulesAndValidationTest`), and whole cases worked
  by hand before the engine ran, each also in every order of its dividends (`TosiWorkedExamplesTest`). With the
  published examples it covers 95.0% of branches across the calculation and validation classes (enforced by
  `tools/check.sh`) and 82% of PIT mutations (0 uncovered, 99% line coverage), allowing the old `TosiModel` differential
  specification to be retired. The endpoint keeps one full snapshot, `scenarios/tosi/wire-contract`, and one `invalid-*`
  scenario (`invalid-no-individual`) for the 400 error-response wire shape.
