# Registered Education Savings Plan (RESP)

## Scope

- Not covered: `src/main/resources/scope/personal-registered-resp.json`, the calculator's own exclusions, and
  docs/model/README.md, Scope (Provinces other than Ontario).

## Sources

- Income Tax Act ss. 146.1 (the arrangement, contribution limits, 31-year contribution period and 35/40-year
  termination), 56(1)(q) (EAP inclusion), 204.9 and 204.91 (1% monthly over-contribution tax, Form T1E-OVP), 204.94 (20%
  additional tax on accumulated income payments, Form T1172, T1 line 41800).
- Canada Education Savings Act (CESA, S.C. 2004, c. 26) ss. 5–6 and Canada Education Savings Regulations (CESR,
  SOR/2005-151) ss. 2, 4, 10, 11 and 15 (Basic CESG, Additional CESG, Canada Learning Bond, EAP apportionment and grant
  repayments).
- Statutory limits, grant rates and income thresholds: `registered/resp.json`.

## How it works

- The RESP calculator (`personal.registered.RespCalculator`, `/api/v1/personal/registered/resp`, the
  `personal-registered-resp` tool) computes one beneficiary's RESP year across contributions, grants, withdrawals,
  excess tax and accumulated income payments.
- **Contribution limits and plan lifetime** (ITA ss. 146.1(2)(i), 204.9(1)): $50,000 lifetime contribution limit per
  beneficiary (no annual limit); 31-year contribution period and 35-year termination deadline (35 / 40 years for a
  specified plan for a DTC-eligible beneficiary). The request is one plan's, its contributions the subscriber's
  (`contributions`); the year's other contributions for the beneficiary, those into other plans, another subscriber's or
  the subscriber's own (this plan's are all `contributions`, taken as the subscriber's, paid alone)
  (`otherContributions`, `bySubscriber`; T1E-OVP Part 1, Section C), count toward the lifetime limit, the excess amount
  and the year's $100 (CESR s. 4(1)(c)(ii), taken as not withdrawn) and earn no grant here; `priorLifetimeContributions`
  is all subscribers' into all plans, and `lifetimeContributionsEnd` and `remainingLifetimeRoom` are the beneficiary's,
  `contributionsInYear` the plan's. The grants paid in their own plans on the other contributions
  (`OtherContribution.basicCesg`, `additionalCesg`) take from the beneficiary's year, s. 5(2)(b)(iii)'s and
  (4)(b)(iii)'s "paid before that time ... in respect of contributions made in the particular year in respect of the
  beneficiary", and from the $7,200, taken as paid on the contribution's day, before this plan's of the same day (a
  convention: the law orders none within a day, but the other plan's grant is a fact given as paid in full, which it
  could be only if paid before this plan's of that day, since paid after it would have been cut by it; the alternative,
  this plan's first, pays here a grant that with the other's passes the year's $1,000 and $100 or $50, s. 5(2)(b) and
  (4)(b)); each is refused where it is more than the Act can ever pay on one contribution (`OtherGrantsWithinAct`): the
  basic grant 20% of it within $1,000, the year's most with carried room (s. 5(2)), the additional amount the higher
  tier's 20% of it within $100 (s. 5(4)), each product to the cent, half up, as this plan's own;
  `unusedBasicCesgRoomEnd`, `lifetimeCesgEnd` and `contributionForFullBasicCesg` are the beneficiary's, `basicCesg`,
  `additionalCesg` and `totalCesg` the plan's. The year's refunds of payments (ITA s. 146.1(1)) from the beneficiary's
  other plans (`otherRefundsOfPayments`) take what they return of the year's own contributions from the year's $100
  (CESR s. 4(1)(c)(ii): "made to, and not withdrawn from, RESPs") and what they return of those before the year of 16
  from s. 4(1)(c)(i)'s, as this plan's refunds do; one the subscriber withdrew (`bySubscriber`) withdraws their excess
  there is when it's made (ITA s. 204.91(1)(b): "withdrawn from a registered education savings plan", any plan), another
  subscriber's none of it (the portion withdrawn is of "such an excess", the subscriber's own; the alternative, any
  subscriber's withdrawal reducing every subscriber's excess, isn't in the words); none reduces the contributions made
  (s. 204.9(1)), and each is walked after the other plans' contributions of its day, before this plan's.
- **Basic CESG** (CESA s. 5(1)–(3), (10); CESR s. 4(1)(c), (d)): each contribution earns 20% of itself, within $1,000 or
  the year's unused room (the room carried plus $500), less the basic grant already paid on the year's contributions,
  through the year the beneficiary turns 17. Each contribution's grant is its own payment, to the cent, half up (a
  convention: the Act gives no rounding; the alternative, down, reads s. 5(2)(a)'s "20% of the contribution" as a
  ceiling). A contribution earns none where, with every other contribution made by the end of its day, it takes the
  total past the $50,000 lifetime limit: s. 4(1)(d) tests "the total of the contribution and all other contributions",
  the contribution whole, so one that crosses the limit earns nothing on the part under it. The words don't bound "all
  other contributions ... made" in time; the end of the contribution's day is the calculator's convention (strictly they
  reach any made before the grant is paid). In the year of 16 or 17 a contribution earns a grant only where $2,000 of
  contributions made before the year of 16 haven't been withdrawn (`contributionsBeforeYearOf16NotWithdrawn`, at the
  beginning of the year, less what a refund in the year says it returns of them, `contributionsBeforeYearOf16`; never
  more than the prior lifetime contributions) or four years before the year of 16 each had $100 of that year's own
  contributions not withdrawn (`yearsWithMin100BeforeAge16`). In those two years both are required, refused where left
  out (`BeforeYearOf16Given`): no other figure of the request says them, the prior lifetime contributions holding the
  year of 16's in the year of 17 and netting no withdrawal; in the others the first is unused, and the second, left out,
  is none, the response counting on from it. A year counts toward the four where its contributions less what refunds in
  it say they return of the year's own (`contributionsOfTheYear`; left out, none: a refund of earlier years'
  contributions doesn't take the year's, CESR s. 2 ordering assisted before unassisted, not years) are $100 or more.
- **The $7,200** (CESA s. 5(10)): each contribution's grant within what the grants paid before it left of $7,200, "at
  any time" (s. 5(2), (4)). Where it cuts a contribution's grant, the additional amount is cut first and the basic grant
  kept (a convention: s. 5(10) names no part; s. 5(4)'s grant "is increased by" the additional amount; the alternative,
  basic first, gives the same total).
- **Assisted contributions** (CESR s. 1): a contribution a grant was paid on, the whole of it (not the part the grant
  was worked on: "a contribution ... in respect of which a CES grant has been paid"), from the day after it was made
  (The year walked in time).
- **Additional CESG** (CESA s. 5(4), CESR s. 4(2), (3)): 20% (up to $100 a year) of each contribution when the adjusted
  income is at or below the first threshold, or 10% (up to $50) up to the second, for single-beneficiary or sibling-only
  plans, less what was paid on the year's earlier contributions. None is paid on a contribution made on or after the day
  assisted contributions were withdrawn (where no beneficiary is eligible for an EAP and it isn't all or part of an
  excess while the year's excess amount is at most $4,000), the day's own included (s. 4(3): "throughout the period that
  begins on the day of the withdrawal"; their grants paid after the day's withdrawals, none is paid on them), or through
  the year where it was in either of the two years before (`assistedContributionsWithdrawnInTwoPrecedingYears`). The bar
  is on the amount "in respect of an individual who was a beneficiary under the RESP at the time of the withdrawal", not
  on the plan's: a withdrawal from any RESP the beneficiary was then under bars it on every plan's contributions, so
  another plan's withdrawal of the year is a fact of its own, the first day of one
  (`otherAssistedContributionsWithdrawalDate`, the other plan's exceptions judged on its facts); the alternative, the
  bar confined to the plan withdrawn from, isn't in the words. A refund of this plan's bars only where it withdraws
  earlier days' assisted contributions: the day's own are not yet assisted when it is made. The income is
  `adjustedFamilyIncome`, the Canada child benefit's for January (for a child born in the year, the first month it is
  set, s. 5(5), (6)).
- **Canada Learning Bond** (CESA s. 6, CESR s. 15): $500 for the first benefit year (July to June) the beneficiary is
  eligible in (plus the optional $25 fee) and $100 for each later one, for resident beneficiaries born in 2004 or later
  in single-beneficiary or sibling-only plans (`siblingsOnly`), applied for before 21, paid into the plan designated for
  it (`clbDesignatedPlan`, left out designated: the bond goes to the trustee of the plan applied for, s. 6(1), one plan
  at a time, ESDC's guide 6.2.4; another plan of the beneficiary's gets none). A benefit year is eligible where the
  beneficiary is under 15 at the beginning of the June before it, or is born during it or that June, and is a qualified
  dependant for at least one month in it, a whole calendar month (Interpretation Act s. 35: a child born June 10 has
  none of the benefit year ending that June 30), on an income at or below the first threshold of the year the benefit
  year begins. With more than three qualified dependants the income must be less than CESA s. 6(2.1)'s A +
  [(B + C + (D × E))/Y], A = F − (B/0.122): B, C and D ($2,308.27, $2,041.94 and $1,942.55 as enacted) adjusted as ITA
  s. 117.1 sets out for each year after 2016 (s. 6(2.2)), those of the year the benefit year begins (s. 6(2.3)), each to
  the dollar (s. 117.1(3)); the result is unrounded, as the Act leaves it, so ESDC's published thresholds (to the
  dollar) can differ from it by under a dollar. A year carries the bond of the benefit year beginning that July, on
  `benefitYearAdjustedFamilyIncome` (left out, `adjustedFamilyIncome`), and for a beneficiary born from January to May
  also the one begun the July before, their first, on `adjustedFamilyIncome` (the benefit's January to June): a
  convention, the Act paying each for a benefit year; the alternative, each benefit year in the request of the year it
  begins, would leave a birth from January to May its first bond in the year before its birth. The thresholds are stored
  from 2022's, the July 2022 benefit year's (a 2023 request's first bond for a birth from January to May 2023); where
  that earlier benefit year begins before them (a 2022 request's, for a birth from January to May 2022) and the bond
  turns on them, the request is refused on `birthDate`. The years the calculator offers (`RespRules.publishedYears`)
  begin the year after the first stored thresholds, 2023, the first whose every bond is worked. Each bond is in the CLB
  account, for a later EAP's part, from the first day of its benefit year or of the first whole month after the birth,
  whichever is later (a convention: the Act sets no day; the alternative, from January 1, would put a benefit year's
  bond in the account before the benefit year begins).
- **Provincial grants**: dispatched through `ByProvince<ProvincialRespGrants>`; Ontario has no provincial RESP grant and
  returns nil.
- **EAP apportionment** (CESR s. 10, T4A box 042): each EAP's parts on the balances immediately before it, the day's
  contributions' grants not in them (The year walked in time): the CLB part A × B / C, the grant part the lesser of A ×
  D / C and what earlier grant parts left of $7,200, the accumulated income part A × E / C, the provincial part A × its
  balance / C, C being the total available (s. 10(2.2): the income, the provincial amounts, and for a resident the CLB
  account and, while earlier grant parts are under $7,200, the grant account), each to the cent, half up. Each part
  follows its formula once: nothing refills what the $7,200 cuts (ESDC's guide, 10.6.3's second series, moves the cut to
  income, which goes past s. 10(2.1)'s words). An EAP larger than the total available is refused on its amount: it would
  be a refund of payments in part, which an EAP is "other than" (ITA s. 146.1(1)).
- **Grant repayments** (CESR ss. 2, 11): a refund of contributions takes the assisted ones first; where no beneficiary
  is eligible for an EAP (`beneficiaryEligibleForEap`), the grant is repaid on them, A / B × C: the grant account and
  the assisted contributions immediately before it (the year's assisted contributions of earlier days in both, the day's
  own and their grants in neither), C the assisted contributions it takes.
- **EAP limits** (ITA s. 146.1(2)(g.1)): a plan may pay an EAP only to a student enrolled at a post-secondary
  institution, in a qualifying educational program or, once 16, a specified one (`Withdrawal.program`). A full-time
  student's payments in the 12-month period ending at one are at most $8,000 until they have been enrolled 13
  consecutive weeks in it (`enrolledThirteenConsecutiveWeeks`); a part-time student's in the 13-week period ending at
  one at most $4,000; either, a greater amount the Minister approved in writing (`approvedEapLimit`). Those are the
  figures from March 28, 2023 (S.C. 2023, c. 26, s. 39(2), (3), deemed in force that day by s. 39(4)); before it the
  paragraph read $5,000 and $2,500 (S.C. 2007, c. 29, s. 18(4), for the 2007 and later taxation years), and each payment
  is tested with the figures of its own day (`registered/resp.json`'s `eapLimits`): the condition is on the plan's
  payment "at any time", so the paragraph as it reads at that time: a 2023 payment before March 28 is held to $5,000,
  and one from March 28 to $8,000 though the 12 months it counts begin before the day, the earlier payments in them
  counted (not the limit of the year, nor of the period's first day, which the words don't name). The periods count
  every EAP made on or before the payment's day and in the period (it holds the same date a year, or 13 weeks, before:
  Interpretation Act s. 28), this year's and `otherEaps` (the plan's earlier years, the promoter's other plans), a
  refused payment never (Refusals gathered): a payment past its limit is one the plan can't make, refused
  (`RespYearWalk`). Within a day the law orders none: the calculator's convention takes the day's withdrawals in the
  request's order, each payment counting the day's earlier ones accepted and itself, so of two that together pass the
  limit the first is paid where it is within the limit alone and the second refused. The alternative not taken, a day's
  payments judged together and all refused, would refuse a payment the plan could make alone, and count one the plan
  can't make (refused for its age or past the total available) against another of its day. The response's
  `eapTwelveMonthLimit` and `eapThirteenWeekLimit` give the two limits in force at the year's end (a convention: one
  figure for the year's response, the one that holds for the year's last payments; a refusal names its own payment's),
  the Minister's greater amount where given. These are the provision's limits on any payment, not a first payment's
  ("the first 13 weeks", as CRA's guide puts the full-time one's usual case).
- **Over-contribution tax** (ITA ss. 204.9(1), 204.91, Form T1E-OVP): 1% a month on the subscriber's excess at the
  month's end: the excess left at the end of the year before plus the subscriber's share of the year's excess amount
  (all subscribers' contributions of the year into all plans past what the lifetime limit left, C), (A/B) × C, A the
  subscriber's contributions of the year so far, B all subscribers' (T1E-OVP Part 3 lines 4 to 12), to the cent, half up
  (a convention: the Act gives no rounding; the alternative, the form's line 11 ratio rounded first, isn't in the Act's
  formula), less the portion of the excess withdrawn. A refund of contributions withdraws the excess there is when it's
  made, none of one that arises later. Withdrawals never reduce cumulative lifetime contributions.
- **Accumulated Income Payment additional tax** (ITA s. 204.94, Form T1172, T1 line 41800): 20% additional tax on AIPs
  (T4A box 040) after any eligible subscriber RRSP rollover reduction (up to $50,000 lifetime). An AIP is a payment
  under paragraph (b) of "trust" (ITA s. 146.1(1)), so it makes repayable (CESR s. 11(3)(c), (4)) the lesser of the
  grant and CLB accounts immediately before it, Y, and (C × Y)/(Y + G), C the fair market value of the plan's property
  then (`Withdrawal.propertyFairMarketValue`; left out, taken as no less than Y + G, the property holding at least the
  balances given, so Y is repaid), G the provincial amounts. Section 11(4) gives one amount for the accounts together:
  each is debited (s. 11(8)) in proportion to its balance, to the cent, half up, the CLB account the rest (a convention:
  the regulation splits none; the formula is linear in each account's balance, so the proportion is what it gives each;
  the alternative, the grant account first, would favour neither by law). The response gives them as
  `eapApportionment.grantRepayment` (with s. 11(1)'s) and `clbRepayment`. The payment comes out of the accumulated
  income a later EAP of the year is apportioned on.

## Readings

- **Payments the plan can't make** (ITA s. 146.1(2)(d.1), (h), (i)): an AIP is refused unless it is after the 9th year
  following the year the plan was entered into, the beneficiary attained 21 before it and no beneficiary is eligible for
  an EAP, or it is in the year the plan must be terminated; a contribution after the contribution period (the 31st year
  following, the 35th for a specified plan) is refused, the plan's terms forbidding it, and so is a withdrawal of any
  kind after the year the plan must be terminated in (the 35th following, the 40th for a specified plan; a year after it
  with no withdrawal is worked: nothing is left to pay out). What the request doesn't say and how it is taken: every
  beneficiary is living and the beneficiary is the plan's only one (s. 146.1(2)(d.1)(iii)(A), (C)), the subscriber
  resident and paid alone ((i), (ii)), no EAP is in the six months after enrolment ends (s. 146.1(2.21)), and no
  beneficiary of a family plan was added after 21 (CESR s. 10(4)). Without the year the plan was opened, neither the 9th
  year nor the contribution period is tested.
- **Refusals gathered** (docs/testing.md, Reference models): the response names every transaction the law refuses: an
  AIP not permitted, a contribution after the contribution period and a withdrawal after the year the plan must be
  terminated in, each refused on its own facts by the request's constraints, and an EAP past its limit, to a beneficiary
  under 16 in a specified program or past the total available, refused in the walk (`DefaultRespNormalizer`,
  `RespYearWalk`). A refused transaction is none made for every one after it, its own day's later ones included: the
  year is walked by date and within a day in the request's order, each transaction tested against what those accepted
  before it leave, so an EAP after a refused AIP is judged on the accumulated income the AIP would have taken, and a
  refused payment counts in no later payment's period (a convention the law doesn't settle by its words alone: a payment
  the plan can't make isn't made, and the limits count payments "paid"). The constraints' refusals are each on the
  transaction's own facts, so the calculator walks the request with those left out, which is the same walk. The
  alternative not taken: the request as given, a refused transaction counted in what follows, so a later one can be
  refused only because of a payment the law refuses. Read again with every refused transaction left out (R1), the
  request refuses nothing more, so that second reading isn't made: each transaction's tests turn only on itself and the
  transactions accepted before it in the walk's order, and R1 keeps those and their order, so every transaction R0
  accepts R1 accepts on the same figures, and one R0 refuses R1 doesn't hold. A shape error (a missing field, a date
  outside the year) is refused alone, the calculation not asked.

## Conventions

- **The year walked in time** (`RespYearWalk`): each contribution's grant is worked on what was paid before it, each
  EAP's parts on the balances immediately before it, each refund's repayment on the grant account and assisted
  contributions immediately before it, and the excess at each month's end. A day's order: the learning bonds in the CLB
  account from it, the other plans' contributions and refunds, this plan's contributions, the withdrawals (in the
  request's order), and last the grants on this plan's contributions of the day. A CES grant, the basic one and the
  additional amount alike (CESA s. 5(4) increases "the amount of a CES grant"), is paid "on application to the Minister"
  (s. 5(1)), made "within three years after the date of the contribution" (CESR s. 4(1)(b)), so never at the
  contribution itself; the request gives days, not the day a grant is paid. The calculator's convention: each grant is
  paid after its contribution's day, so the contribution is assisted (s. 1: "a contribution ... in respect of which a
  CES grant has been paid", a fact at the time it is read) from the next day, and every withdrawal of the day reads the
  plan as it stood at the day's start: the day's grants are in neither the grant account nor the assisted contributions
  "immediately before" a refund (s. 11(1)), an EAP (s. 10) or an accumulated income payment (s. 11(4)), and `eapRoom`
  reads the plan at the start of its day. One rule for the whole walk; the alternatives not taken: the day's grants paid
  before its withdrawals (a grant at its contribution, which the Act's application never gives), or an order of the
  request's within the day (the request has none to give).
- **A refund that takes the day's own contributions** (CESR ss. 2, 4(1)): s. 2 puts assisted contributions first and
  unassisted ones made after 1997 before those made before 1998, and leaves the order among unassisted contributions
  made after 1997 open. The request says how much of a refund returns the year's own contributions
  (`Withdrawal.contributionsOfTheYear`); the calculator's convention takes the day's own contributions last among the
  year's: a refund takes them only where what it returns of the year's goes past the year's earlier contributions not
  withdrawn, and only as far as its part past the assisted contributions goes (s. 2(a)); among the day's own, in the
  order given. The part of a contribution so taken earns no grant, basic or additional (s. 4(1): a grant "in respect of
  a contribution that has been made to an RESP and has not been withdrawn"); the part left earns its grant as any
  contribution does, its conditions (s. 4(1)(c)) read after the day's withdrawals. Left out, `contributionsOfTheYear` is
  none, so a refund takes none of the day's own. The alternative not taken, the day's own first among the year's, would
  cost a contribution its grant while contributions no grant can now be paid on stood before it. A refund that withdraws
  no assisted contribution repays nothing and bars nothing (ss. 4(3), 11(1): "if assisted contributions are withdrawn"),
  and the additional amount's limit counts only amounts paid (CESA s. 5(4)(b)(iii)). The type states the withdrawal's
  purpose and the facts bound it: one typed for post-secondary education repays where no one is eligible, and one typed
  as an excess is excepted only as below. None is repaid on a withdrawal that is all or part of the excess there is at
  the time while the year's excess amount (ITA s. 204.9(1), the year's contributions so far past the room, withdrawals
  not netted) is at most $4,000 (s. 11(2)); one typed as an excess withdrawn while there is no excess, or past it, is a
  refund like any other.
- **Residence** (`residentInCanada`) is one fact for the whole year: resident at each contribution and before each
  bond's payment (CESA s. 7(c)), at each EAP (CESR s. 10(3)), and for the year's grant room (CESA s. 5(3) B leaves out
  only a year throughout which the beneficiary wasn't resident); or at none of them. A change of residence during the
  year isn't expressed (Scope).

## Rounding

- Amounts are written to the cent, half up (docs/model/conventions.md, A form's precision).

## Indexing and years

- The $50,000 lifetime limit, $500/$1,000 annual CESG caps, $7,200 lifetime CESG cap and the bond's $500 and $100 are
  fixed in the statutes and not indexed (the bonds stop at $2,000, the most the Act's benefit years give: the $500 and
  fifteen of $100, ESDC's RESP guide, chapter 6; a guard on a prior total given, since CESA s. 6(2) itself names no
  total). The first and second thresholds (ITA s. 117(2)(a), (b)) and s. 6(2.1)'s B, C and D follow federal indexing:
  each year's from the year before's before rounding, at the year's factor to three decimals, to the dollar
  (docs/model/conventions.md, Published and projected years, and indexing).

## In the projection

- `RespBook` keeps each RESP account's pools (contributions, the assisted ones among them, CESG, CLB and accumulated
  income), each beneficiary's lifetime figures and the EAPs paid them, and each subscriber's AIP reductions used; every
  figure of the law is `RespCalculator`'s, which it asks with the pools and the beneficiary's figures, each request of a
  year stating the year's facts as the others do:
  - Contributions are dated on their actual days in every request `RespBook` sends to `RespCalculator` (for this plan's
    `contributions` and other plans' `otherContributions`), so `RespYearWalk` tests each contribution against the
    $50,000 lifetime limit when it is made (CESR s. 4(1)(d): earlier contributions within the limit earn CESG even if a
    later contribution in the same year crosses $50,000), and earlier contributions become assisted from the day after
    they are made. A refund while the subscriber has a net excess is split into `EXCESS_WITHDRAWAL` for the excess part
    first and `NON_EDUCATIONAL_REFUND` for the remainder, so CESR ss. 11(2), 4(3)(c), and 5(2)(d) spare grant repayment
    and the additional-CESG bar when the year's excess amount is at most $4,000. Net annual grants (grants earned less
    any repayment on same-year grants not yet held in the cash grant pool) are deposited into the RESP ledger at year
    end.
  - On December 31, each beneficiary's grants and CLB on the year's contributions, shared equally among those the basic
    grant is still paid for (all of them when none is), on the family adjusted income of the second year before for the
    grant (the Canada child benefit's base year for January, ITA s. 122.6) and of the year before for the bond (its base
    year from July); the response's assisted contributions join the plan's, and its count of years with $100 or more
    before 16 the beneficiary's. Where `BaseYearIncomes` holds no base year (`opening.yearBefore` and
    `opening.twoYearsBefore` seed pre-plan base years at plan start when provided; otherwise January's in the first two
    years or July's in the first is missing), the year's own adjusted income stands in. The request carries the year's
    refunds of the plan, each the beneficiary's equal share of it (among the plan's beneficiaries born and living) with
    what it returns of their contributions, on their equal share of the grant account and assisted contributions
    immediately before the first, so the calculator takes the contributions they returned, nets them from CESR s.
    4(1)(c), withdraws the excess with their share and bars the additional amount from the first that took assisted
    contributions (s. 4(3)); the two years after such a refund are sent as
    `assistedContributionsWithdrawnInTwoPrecedingYears`. A refund takes the plan's assisted contributions first (s.
    2(a)), which the year's own are none of; what each share takes past its share of them returns the beneficiary's
    contributions of the year in the plan first, as far as they go, and then those before (a convention: s. 2 orders
    assisted before unassisted, not years; the alternative, the earliest first, would take the contributions before the
    year of 16 first). The beneficiary's contributions before the year of 16 not withdrawn are the opening's and the
    year's shares before then, less what refunds returned of them. A refund that withdrew assisted contributions from
    another of the beneficiary's plans is sent to this one's as `otherAssistedContributionsWithdrawalDate`, the year's
    first, barring its additional amount from that day.
  - A beneficiary of several plans: the grant room, the year's most, the additional amount's first $500 and the lifetime
    limit are theirs across plans (CESA s. 5(2)(b), (4)(b): the grants "paid before that time ... in respect of the
    beneficiary"; CESR s. 4(1)(d); ITA s. 204.9(1)), so each plan's request carries their shares of the year in the
    other plans as `otherContributions`, dated as that plan's request dates them, and those plans' refunds of their
    shares as `otherRefundsOfPayments`, each by the subscriber where the plans' owner (the account's ledger's, the
    survivor after a rollover at death) is the same. The year's contributions not refunded are dated December 31, so the
    plans need an order on it: the accounts' (a convention), each plan's request with the grants of the plans before it
    and none yet on those after, the calculator taking other plans' contributions first within a day; the alternative,
    ESDC's proration of a day's requests across plans (its guide, 5.7.1), is the program's administration, not the Act's
    "paid before that time". The lifetime figures add each plan's year, and the unused room and the years of $100 before
    16 come from the last plan's response, which holds the others' contributions and refunds. The learning bond is paid
    into one plan at a time (CESA s. 6(1): to the trustee of the plan applied for; ESDC's guide, 6.2.4): the first of
    the beneficiary's live plans in the accounts' order (a convention, the plan stating no designation;
    `clbDesignatedPlan` false for the others). `CESG_MAXIMUM` contributes what the plan's December 31 responses for its
    beneficiaries' shares so far say more would earn basic CESG on, built as December 31 builds them (the plans before
    it with their grants, those after with none, the same subscriber), on no income: the basic grant's room turns on
    none.
  - The over-contribution tax (ITA ss. 204.9(1), 204.91(1)): each subscriber's excess for each beneficiary is theirs
    across their plans for the beneficiary, so on December 31 it is asked once for each pair, of the subscriber's first
    live plan for the beneficiary in the accounts' order: the December 31 request with the beneficiary's contributions
    in it and in their other live plans (by the subscriber where the plans' owner is the same) on the days they were
    made, each their share of each contribution (their share of the year's so far less their share before it, so the
    shares add up to December 31's), the plans' refunds of the year on their days. The excess at a month's end reads the
    contributions "made in the year and before that time" (s. 204.9(1)), so it takes them on their days, not on December
    31 as the grants' convention dates them; it reads no grant, so the grants' convention doesn't bear on it. The
    alternative, the tax from a December 31 request, would tax a year's new excess for December alone. The tax is
    scheduled on its statutory due date within 90 days after the end of the year (ITA s. 204.92, adjusted past holidays
    under Interpretation Act s. 26; settled on December 31 in the plan's last year), and the response's `yearEndExcess`
    is the subscriber's excess for the beneficiary carried to every request of theirs of the next year as
    `priorYearEndExcess` (Form T1E-OVP Part 3 line 1, January), so an excess is taxed each month until withdrawn: a
    refund of the year withdraws the excess there is when it is made (s. 204.91(1)(b)), and the contributions returned
    at the plan's end withdraw each beneficiary's equal share of them. The opening gives the excess remaining at the end
    of the year before the start (`excessContributionsByBeneficiary`). After a subscriber's death, the deceased's excess
    continues to be taxed (ITA s. 204.91(4): the estate is deemed to be a continuation of the subscriber) until
    withdrawn from the plan, with subsequent refunds by a surviving subscriber reducing it.
  - A withdrawal with a beneficiary at school in the year is an EAP first, within the grant and income pools and the
    payment's own limit (`eapRoom`: the EAPs of the 12 months ending at it, or of 13 weeks part-time, the earlier ones
    counted; none once enrolled full time 13 consecutive weeks, read from the school's months taken whole), apportioned
    by the calculator (CESR s. 10) and taxed on the student's return; the rest is a refund of contributions. With none
    at school, a refund of contributions, the grant repaid on the assisted ones withdrawn (CESR s. 11(1); assisted
    first, s. 2(a)).
  - In the plan's last year (35 or 40 after it opened), the rest of the plan after its contributions is an accumulated
    income payment: the grant and CLB accounts are repaid as the calculator gives (CESR s. 11(3)(c), (4)), on the plan's
    pools and the property's value immediately before it, the account's balance, the contributions returned to the
    subscriber, and what the subscriber's RRSP room and lifetime $50,000 reduce (T1172) rolls to their RRSP, the
    remainder is income on their T1 with Part X.5's tax on line 41800.
- The opening's facts: `RespAccount.assistedContributionsBalance` (empty: every contribution taken as assisted, the
  assumption that only a statement can correct), `eapCesgByBeneficiary`, `recentEapsByBeneficiary`,
  `contributionsBeforeYearOf16NotWithdrawnByBeneficiary` (left out, the beneficiary's lifetime contributions: every one
  made before the year of 16 where the start is no later, none withdrawn where the opening states none; required, and
  never more than the lifetime contributions, for one who attains 17 in the start year with contributions, whose
  lifetime figure holds the year of 16's: `RespOpeningFacts`), `yearsWithMin100BeforeAge16ByBeneficiary` (left out,
  none: the opening stating no such year; required for one who attains 16 or 17 in the start year with contributions
  before the year of 16 under s. 4(1)(c)(i)'s $2,000, where s. 4(1)(c)(ii) decides the grant),
  `assistedContributionsWithdrawnYear` (before the start; left out, no withdrawal stated, none),
  `excessContributionsByBeneficiary` (the plan's subscriber's excess for each beneficiary remaining at the end of the
  year before the start, T1E-OVP Part 3 line 1 for January; left out, none; at most the beneficiary's lifetime
  contributions, the years' excess amounts being parts of contributions made, and the same in each of the subscriber's
  plans for the beneficiary that states it: `RespOpeningFacts`), and the subscriber's
  `Taxpayer.Opening.aipRrspReductionsUsed`. A beneficiary's figures (`...ByBeneficiary`) are theirs across their plans:
  each is read from the first of their plans that states it (the subscriber's excess, of the subscriber's plans for
  them), and plans that state one must agree (`RespOpeningFacts`, refused on the later plan's field); its checks read
  them so, a plan's figure held against the beneficiary's others whichever plan states them, and one required that none
  of their plans states is asked of their first plan. The years assisted contributions were withdrawn are each plan's.
- Every request the plan makes is built in one place (`RespRequests`), which gives as none what no plan has: a
  province's grants (their balance and lifetime total), the Minister's greater limit on an EAP and the learning bond's
  administration fee (the trustee's). A plan's beneficiaries are resident in Canada; `siblingsOnly` is computed from the
  plan's parent relationships (CESR ss. 4(2), 6(1)(d)) and `qualifiedDependants` counts the household's living children
  under 18 for the July benefit year (CESA s. 6(2.1)). Family plans (`family: true`, required with multiple
  beneficiaries, refused with `specifiedPlan`) enforce blood/adoption connection (ITA s. 146.1(2)(j)(i)), age under 21
  at entry (s. 146.1(2)(j)(iii)), and stop accepting contributions once no living beneficiary is under 31. Joint plans
  (`coOwnerId`, spouses or former-spouse co-parents under s. 146.1(1)) pass outside the estate to the surviving joint
  subscriber. Post-secondary expenses marked `schoolCost: true` draw from the student's live RESP(s) first (EAPs before
  contributions), and `eapDrawdown` (`LOW_INCOME` or `FULL_ROOM`) automatically draws available EAP room at year end
  while a beneficiary is enrolled. At a subscriber's death, no deemed disposition occurs on the final return: any gain
  on satisfaction of a subscriber's interest is ordinary income under ITA s. 146.1(7.1)(b), so s. 39(1)(a) and s. 54
  exclude the interest from capital property (s. 70(5) does not apply) and s. 146.1 has no deemed-receipt-at-death rule;
  instead, s. 146.1(1) `"subscriber"` (c) passes the subscriber's rights to whoever acquires them (surviving joint
  subscriber or estate).

## Verification

- Verified against the published examples (`src/test/resources/published/resp/`, `RespPublishedExamplesTest`: ESDC's
  RESP user guide for annual Basic and Additional CESG limits, part-time EAP limits, and EAP apportionment), pure-JUnit
  tests worked from the Act and the regulations before the engine ran (`RespCalculatorTest`: the basic and additional
  grants and their room, the lifetime limits, the 16 and 17 rule, the bond and its benefit years, each EAP's
  apportionment and limits, the refunds and repayments, the tax on an excess and the subscriber's share of it, the
  accumulated income payments and their tax, the thresholds past the published years and every refusal), whole cases
  worked by hand before the engine ran (`RespWorkedExamplesTest`: another plan's grants paid on the day and the day
  after, a refund on its contribution's day, the lifetime limits cutting each grant, the bonds of a year of birth, the
  subscriber's share of an excess, each EAP on the balances the ones before it left, plus the Tier 1/2 Additional CESG,
  CLB larger-family boundary, age 16/17, EAP/repayment, T1E-OVP and T1172 cases), with validator refusals tested in
  `RespCalculatorTest` while the endpoint keeps a representative `invalid-*` scenario for the 400 response's shape; held
  to JaCoCo branch coverage of 95% or more and PIT mutation testing; and the outside-in form-line and statute manifests
  (`tools/citations/manifests/`: the T4A's RESP boxes, Form T1172, the T1E-OVP's Area 3, ITA ss. 146.1 and 204.9 to
  204.94, the Canada Education Savings Act and its regulations). Its exclusions are in
  `src/main/resources/scope/personal-registered-resp.json`.
