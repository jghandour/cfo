# The plan's corporations

## Scope

- Not covered: docs/model/README.md, Scope (non-CCPCs, an acquisition of control (at a death, by a freeze, by a trust's
  rollout), a change of year end, a 52–53-week fiscal period, s. 85 freezes, LCGE at a freeze, anti-avoidance Part III.1
  10% tax, and non-Ontario provincial rules).
- Calculator rules for T2 tax, TOSI, corporate attribution, and shareholder debts are in docs/model/corporate-tax.md,
  docs/model/tosi.md, docs/model/corporate-attribution.md, and docs/model/shareholder-debts.md; this file covers how the
  projection wires and books them.

## The corporation and its year

- **Expenses**: a corporation's share of a budget expense or running cost is deducted according to its `ExpenseCategory`
  (100% for PHSP medical/dental and s. 67.1(2) meal exceptions — the six-event calendar-year cap on `STAFF_EVENT` is
  left to the plan; 100% from business income for up to two `CONVENTION` events per taxation year under ITA s. 20(10) —
  when more than two conventions occur in a taxation year, the planner selects the first two chronologically (tie-broken
  by input order on the same day) as an explicit planner's convention, meal portions under s. 67.1(3) are entered
  separately as `MEALS_AND_ENTERTAINMENT`, territorial-scope and organization conditions are left to the plan, and
  manual `beforeStart` starts the count at zero — with additional conventions in the year or conventions without a
  business non-deductible under s. 18(1)(b); 50% for meals and entertainment; 80% for long-haul truck drivers' meals
  from business income; 0% for club dues, fines/penalties, corporate-owned life insurance premiums, and
  non-income-earning outlays), deducted from business income while the business runs and from investment income
  thereafter unless specified otherwise. A full-share direct `DONATION` marked `inKind: true` from one of the
  corporation's non-registered accounts liquidates securities directly to the charity up to fair market value (funding
  any shortfall in cash, and falling back to household cash after the corporation closes): positive gains (ITA s.
  38(a.1)) carry 0% taxable inclusion, nil AII/AAII/NERDTOH, and 100% immediate CDA addition on the payment date (s.
  89(1), available to same-year capital dividends under s. 83(2)), depreciated dispositions (s. 38(b)) route through
  Schedule 6 and suspended-loss rules, and the full fair market value enters `donations` (s. 110.1(1)(a)).
- **Its business**: its `businessIncome` (with its `hst`), `runningCosts` and `beforeStart` are the plan's shared
  business types (`planning.business`), one meaning for any owner: the business income its yearly income before the
  running costs and expenses the plan lists apart, the HST's sales their own figure; what they earn and cost by date
  (`BusinessAccruals`) and the HST requests on its fiscal years (`BusinessHstRequests`, `HstMethod`) are shared too, a
  corporation's own defaults (its business for the whole plan; its running costs' starts and growth,
  `CorporationNormalizer`) and its corporate associates' supplies its own (`HstRequests`), with associated sole
  proprietorships' supplies (ETA s. 127(2), (4)) added by `planning.projection.HstAssociates`. A corporation's HST year
  is its fiscal year, its taxation year (ETA s. 123(1) "fiscal year" (c); an annual filer's reporting period, s.
  245(2)(a)), so its months, quarters and threshold periods are that year's; only the small supplier test's quarters are
  calendar quarters (s. 148(1)). A method change's `fromYear` is the fiscal year ending in that calendar year (s.
  249(1.1), as the rows are), the election taking effect on its first day (Streamlined Accounting (GST/HST) Regulations
  s. 16(1): "to take effect on the first day of the reporting period"); a person's business's fiscal year is the
  calendar year.
- **Dated cash-flow run**: each corporation runs its taxation year (its fiscal period, s. 249(1)(a), from the day after
  its last year end to its `taxYearEnd`, defaulting to December 31) by date (accruing business income, quick-method HST
  kept, and running costs without a `frequency` at each month end; paying running costs with a `frequency` on their
  payment dates; applying payroll, dividends, expenses, loan repayments, insurance proceeds, and tax payments). Payments
  draw from the corporation's cash-flow account, then its other cash accounts in order, then its investments by value
  (or the corporation's custom drawdown order), with minimum balances spent last; unpaid amounts become a shortfall with
  warning. Surpluses remain in cash unless invested or paid out. For a corporation whose taxation year does not end
  December 31, its open year is also valued at each December 31 (and at a shareholder's death) by running its open year
  through December 31 and pricing its accrued corporate tax on a short year ending that day (s. 125(5)(b)), without
  filing a return.
- **The year's row**: each taxation year is reported in the calendar year it ends in (s. 249(1.1)), its row giving its
  first and last days (T2 lines 060 and 061; the last a wind-up's day where one ends it). An amount the plan gives a
  year of (business income, running costs) accrues over a taxation year split at January 1, each calendar year's part
  its own year's amount over that year's days. The Employer Health Tax is a calendar year's (Employer Health Tax Act s.
  2.1, 5(1): the return for a year is due March 15 of the following year), booked on that year's December 31: a taxation
  year deducts the EHT of the calendar year whose December 31 it holds, a planner's convention for when the deduction
  falls; when a closing taxation year spans January 1, it also books and settles the closing calendar year's EHT on its
  last day (and a short closing year ending before December 31 books its calendar year's EHT on its last day), since no
  later taxation year will follow to book it. Payroll, its remittances and the EHT stay each calendar year's: a taxation
  year pays the remittances and EHT instalments due on its days from the payroll of the calendar year each belongs to,
  and the return's balance of the year it deducts where due in it, else in the next.
- **Association and the business limit, by each corporation's year**: a corporation's association is asked over its own
  taxation year's days (s. 256(1): "in a taxation year if, at any time in the year"; docs/model/association.md, In the
  projection), as are its business limit and grinds (s. 125(2), (5.1)), its persons not at arm's length, its HST year's
  associates (at its preceding taxation year's end), its s. 129(6) loans' (the lender's year) and its Reg. 108(1.2)
  remitter's associates (the employer's year ending in the calendar year); the EHT's associated employers stay the
  calendar year's. The calendar year's request holds each member's year ending in it, Schedule 23 being one agreement
  for the calendar year. Where every member's year is the same, its groups are the association calculator's for that
  year. Otherwise two members share a group where each is associated with the other in its own year, the pairs closed
  transitively (A with B and B with C put the three in one agreement, though A and C may be associated in neither's
  year: conservative, `CorporateTaxRequests.mutuallyAssociated`); a corporation B associated with a member A in A's year
  but not with A in its own is outside A's group, given on its first member as `outsideAssociates` with a
  `businessLimitShare` of 0, given (s. 125(2) leaves B's own limit at $500,000, so the agreement's percentage gives B
  nothing, and A's best agreement gives it 0%), and B's figures for its years that ended in the preceding calendar year
  as filed, its taxable capital for the last of them (s. 125(5.1)(a)(iii)) and its adjusted aggregate investment income
  for each ((b) E), never an open run's; B's own row is associated as its own year has it. A corporation associated in
  its preceding year and not in this one grinds on its own taxable capital for this year (s. 125(5.1)(a)(ii)), by its
  taxation year. A group whose members' years end on different days in the calendar year is filed at each member's own
  year end (s. 125(3), Schedule 23 "for each tax year ending in that calendar year"): the cohort closing has the group's
  members outside it (closed earlier in the calendar year, or not yet) as an outside associate whose percentage is
  given, as filed where it closed earlier, else as the plan's last run filed it, so the agreement's policy shares what's
  left among the cohort and the calendar year's percentages never pass 100% (s. 125(3)(a)); their grind figures as filed
  for their years ended in the preceding calendar year. In the plan's first run a member not yet closed has no
  percentage filed: it's a stand-in row (its active business income from a copy of its open year finished with the flows
  known so far, or, where no year is open day by day, its business income accrued over its days; its opening), the
  agreement chosen over both and the cohort's own answers taken. At the group's last close of the calendar year (every
  other member closed earlier in it) the agreement is chosen once more, over every member's year as it ended: the
  members filed earlier are rows of the cohort's request as they filed, none an outside associate, and that agreement is
  the one the calendar year files (Schedule 23, line 050: one agreement for the calendar year; s. 125(3)). When a
  corporation closes after its regular year end in the same calendar year, its second taxation year ending in that
  calendar year is nested beside the first (`earlierYear` holds the first, the outer row the closing year) and files its
  own request for the calendar year with `opening.precedingCalendarYear` from the first year's opening and
  `firstYearBusinessLimit` from the first year's Schedule 23 column 6 (s. 125(5)(a), (b)); by convention, the second
  year's agreement assigns each associate its first-year percentage (`outsideAssociates`), so associates with one
  taxation year ending in the calendar year keep their filed returns unchanged and the second year's limit is the
  first's prorated by its days. A member filed earlier whose return it moves is reassessed
  (`CorporateReworks.reassessGroupAcross`): its row for the year shows the return as reassessed, the year's net tax as
  filed stays what it filed, and what the reassessment adds to its net tax (or refunds) is owed with the balance of its
  next year, whose row shows the notice (`reassessedByPayers`, `payersCarryBackTax`). Its next year's opening is worked
  out again from the return as reassessed (its GRIP, s. 89(1) "general rate income pool", and RDTOH at the reassessed
  year's end, its last year's taxable income and business limit, its instalment bases), so that year's return is filed
  on it. What that year had already done on the return as filed (in step with the household: dividends typed against the
  pools, instalments paid) stands as done, its own return finding it as any year's does; so the plan is run again, the
  earlier member filing on the last run's agreement (it takes what the later members' last-run percentages leave), until
  a run reassesses none. A reassessment that changes sign from one run to the next (an agreement that depends on what it
  decides) stops counting, so the runs end; one that stands in the last run, turned or at the runs' limit, is booked as
  above with the warning `CORPORATE_YEARS_NOT_SETTLED`, its amount the net tax's change (or, the tax the same, the
  largest pool's); every amount is still booked as above. The year's request as filed and as asked then hold the group
  whole, the earlier members' rows in their filed form: the request the last close's calculator answered, not the one an
  earlier member asked at its own year end, which the response doesn't keep. A wound-up member reassessed on the group's
  agreement has no later balance of its own; the plan's next run files its closing year on the settled agreement. A loss
  carried back in a cohort whose group reaches beyond it reworks the calendar year's full group request. A group member
  whose taxation year ended in the plan's start calendar year before the plan's start is passed as an outside associate
  using its `opening.businessLimitShare` and `opening.precedingCalendarYear`.
- **Reworks and carry-backs by taxation year**: `CorporateReworks`, `Reassessments`, `LossCarryBacks`, and the
  carry-back ledger key every filed return and reassessment by the corporation's own `TaxYear`, and response maps
  (`lossCarryBack.netCapitalLosses`, `lossCarryBack.nonCapitalLosses`, `reassessedByPayers[].year` and `lossYear`) name
  each taxation year by its last day (`LocalDate`). Where two taxation years end in one calendar year (a short closing
  year after a regular year end), both carry back and are reworked independently under their own last days and inclusion
  rates with no rate blending.
- **Part IV where the payer's year ends on another day** (a year end other than December 31): a holder's Part IV tax on
  a connected payer's dividend is its share of the payer's dividend refund "for its taxation year in which it paid the
  dividend" (s. 186(1)(b)), the share the dividend is of "all taxable dividends paid by the payer corporation in its
  taxation year in which it paid the dividend" ((ii)). So the holder's Schedule 3 has a row for each of the payer's
  taxation years its dividends were paid in (column D), each with that year's figures given (`payer`: lines 460 and 465
  and the refund, from the payer's own return), the dividends as received, what the payer elected a separate taxable
  dividend non-eligible (s. 184(3)(d)(ii), s. 185.1(2)(c)); the payer's row isn't in the holder's request, its year
  ending on another day. A holder's year touches at most two of a payer's. The one the payer has closed gives its return
  and the dividends as its close left them. The one still open when the holder's year closes (a December 31 payer's
  March dividend to a June 30 holder; a June 30 payer's October dividend to a December 31 holder) isn't known: the
  holder files on that year as the plan's last run filed it (never fewer taxable dividends paid than this run has it
  paying already), and in the plan's first run on its dividends paid so far with no refund, so no Part IV on them. When
  the payer's year closes, each such return is reassessed with the payer's figures and its dividends' types as its close
  left them (a designation undone or an election under s. 185.1(2) made at its close among them: (c) deems each holder
  to have received the parts when the original was paid), and its own holders' returns in its calendar year's request
  with it: what each moved by is owed with its next balance, a notice on that year's row (`reassessedByPayers`, the year
  found the calendar year the payer's year closed in; `payersCarryBackTax`), its rows and its request as filed, and its
  RDTOH and GRIP moved in the opening after its open year, which had already opened from them as filed. Once the plan's
  runs agree, the last run's figures are the year's and nothing is reassessed; such a reassessment makes the plan run
  again as a group's does (`YearsReassessedAcross.recap`: its measure the net tax's change, else the largest pool's, one
  that changes sign between runs no longer counting), the holder filing on the last run's figures, and one that stands
  in the last run, turned or at the runs' limit, is booked with the warning `CORPORATE_YEARS_NOT_SETTLED`
  (`YearsReassessedAcross.warnings`). A payer's year still open at the plan's end is never filed, so the holder's last
  returns keep the figures they were filed on. Where a payer's close pays a holder a different amount or capital portion
  than the holder's closed year received, the settled flows are recorded for the next run (`LastRunPools`) so the plan
  converges; safe income on hand (s. 55(2)), dividend-refund reassessments from carry-backs or superficial losses,
  cross-cohort wind-ups, and pool dividends in step across year ends all run and settle across runs.
- **Tax instalments and iteration**: instalments are based on prior-year tax less current-year dividend refund (s.
  157(3)(b), (3.1)(b); none if tax is $3,000 or less, s. 157(2.1)). Because tax depends on cash flows and vice versa,
  the corporate year iterates until tax payments and closing subsidiary pay-ups settle; once a cycle repeats, each day's
  instalment is floored at the highest amount required so far (overpaying by a few cents reduces the final balance and
  avoids instalment interest under s. 161(2)).
- **Start year before plan start**: for a plan starting after its taxation year's first day, the T2 of its year that
  includes the start takes pre-start activity on the return without moving cash: `beforeStart` business income and
  expenses (or accrued business income, running costs — accrued by days or paid on their `frequency` dates before start
  — and quick-method HST kept from the year's first day to the day before start; a running cost with no start from its
  taxation year's first day, as an undated business income), pre-start account earnings (`slipsBeforeStart` or accrued
  yields), pre-start salaries and employer CPP/EI, pre-start dividends paid, and instalments due before start.
- **Salaries and arrears**: salaries pay a `FIXED` amount or a wage-indexed limit (YMPE, YAMPE, or maximum RRSP room =
  next year's RRSP dollar limit / 18%, spread over the year's scheduled pays). A salary is paid only as far as free cash
  covers gross pay plus employer CPP/EI and trust-held remittances (s. 227(4)); unpaid amounts warn (`SALARY_NOT_PAID`),
  accrue as `salariesOwing`, and are retried at subsequent pays and each December 31 (oldest first; deducted under s.
  78(4) rules in docs/model/corporate-tax.md). The arrears are kept by the payer's taxation year (`SalaryArrears`): what
  it owes is accrued on its year's last day, and pay made up in a later taxation year is that earlier year's, with the
  day it's paid (s. 78(4): "180 days after the end of the taxation year in which the expense was incurred"). Unpaid
  salary at an employee's death is a right or thing (s. 70(2)), taxed on the final return or a separate rights-or-things
  return if lower (`rightsOrThingsTax`), and paid to the estate for its heirs as the corporation can.
- **Solvency and closing**: declared dividends cannot leave the corporation unable to pay liabilities as they come due
  or leave assets below liabilities plus stated capital (OBCA s. 38(3)); excess declared dividends are cut latest first
  (warning `DIVIDENDS_NOT_PAID`). The household's draws are held to it at the year's end, against the stated capital
  left (Stated capital, below); a corporation closed by then keeps none, its winding-up having paid it out. At closing
  (`closes`), the income tax, payroll tax and trust-held remittances owing (the Crown's claims, which the Act doesn't
  subordinate: Legislation Act, 2006 s. 71) are held first; any unpaid wages (`salariesOwing`) are retried on the
  closing day through payroll, with up to three months' wages paid in priority to ordinary creditors (OBCA s. 221(1)(b),
  through the province's corporations statute) and any residue ranking rateably with shareholder loans and
  inter-corporate loans; ordinary creditors (shareholder loans and inter-corporate loans) are repaid from what is left
  before any property is distributed among the shareholders (OBCA ss. 221(1)(a), 238(1)(c), (d)); and the remaining cash
  is wound up through the corporate tax calculator (s. 84(2) paid-up capital return and dividends, or s. 88(1) tax-free
  wind-up into a sole corporate parent when `distributedOnWindingUp` is set). A year run past the plan's end to the
  estate's wind-up day (docs/model/shares-at-death.md) whose own closing falls after that day runs as filed to the
  wind-up day, not as its closing: the wind-up ends its year (s. 88(1), 84(2)). A closing corporation holding shares of
  another still-open plan corporation is refused unless wholly owned by a corporate parent, in which case those shares
  pass to the parent at cost (docs/model/projection.md).
- **Stated capital**: each class's account (`shareClasses[].statedCapital`, OBCA s. 24(1)), its paid-up capital where
  left out: the ITA's paid-up capital is the corporate law's as its own provisions adjust it (s. 89(1) "paid-up capital"
  (b)(iii)), so a grind before the plan (s. 84.1(1)(a), 85(2.1)) leaves the paid-up capital below the account. The two
  are separate figures, each the corporation's records', and no provision bars either from exceeding the other (the
  provisions s. 89(1) lists set the paid-up capital apart from the account, not only below it: an amalgamation's, s.
  87(3)), so nothing refuses an account below the paid-up capital. The corporation's stated capital left, which its
  dividends' (s. 38(3)(b)) and purchases' (s. 30(2)(b)) tests read, is its classes' accounts, plus what the plan's
  issues received (s. 24(2): a freeze's new shares, the consideration, which is also their paid-up capital), less what
  redemptions deducted (s. 35(1): the class's account by the shares redeemed over its issued shares) and what the
  closing returned. A freeze's exchange takes the frozen shares' part of each class's account to the frozen class, as s.
  86(2.1)(a) takes their paid-up capital: the plan takes the exchange as a change of shares into another class (s.
  35(4)), not a purchase of the old shares (s. 35(1)) and an issue of new ones (s. 24(2), or (3)(a)(i) adding the whole
  or any part of the consideration). The freeze isn't given as either, the two leave the corporation's stated capital of
  all classes the same where the issue adds the old shares' account, and the change of shares is the one that needs no
  figure the plan doesn't have (an issue under s. 24(3) adds what the directors choose); a freeze redemption deducts the
  redeemed shares' part of the frozen class's account, kept beside its paid-up capital and worked as that is (the
  class's by the value redeemed over the value left, every frozen share redeemable for the same, all of it with the last
  share), and an earlier estate's redemption, class by class, its shares' paid-up capital and their part of the class's
  account past it (the shares at death calculator's, `Redeemed.statedCapital`, docs/model/shares-at-death.md,
  Conventions); the classes the estate's shares leave are cut by the same part, the shares redeemed of the class's
  issued (`Shareholders`, s. 35(1) as the calculator reads it). The plan returns no capital otherwise (no reduction
  under OBCA s. 34, no s. 84(4) distribution), so a redemption and the closing are the only deductions; where an account
  is its paid-up capital the two move by the same amounts.
- **A holder's loss on the shares (s. 112(3))**: a corporate holder's loss on a closing corporation's cancelled shares
  is less the taxable dividends deductible under s. 112 and the capital dividends it received on them (s. 112(3)(b), the
  corporate tax calculator's wind-up, docs/model/corporate-tax.md). A person's loss on them, the paid-up capital
  returned less their adjusted cost base, is less the lesser of the capital dividends they received on them and the loss
  less the taxable dividends they received on them (s. 112(3)(a), `capital.ShareLoss`), class by class, each class's
  part of the payout as the calculator gives it (`WindUpYear.classPartsOf`; the winding-up's capital, eligible and
  non-eligible dividends each its own dividend, shared among the person's classes by their s. 84(2) dividend on each, s.
  88(2)(b)(i)). The dividends it counts: those received before the plan (a person's holding's
  `capitalDividendsReceivedBefore` and `taxableDividendsReceivedBefore`; a holding passed on at a death or a rollout
  carries none to the one receiving it, who didn't receive them), those the person received from it in the plan's years
  before the winding-up, and the winding-up's own. The plan's are what its books paid the person (class dividends, those
  out of its pools, a scheduled dividend income, a dependant's part of a funding class's) and each taxpayer's part of
  the household's funding draws as typed when paid, less what the payer's year paid taxable instead of their capital
  dividends (shared among a day's as the household's books share it); each the person's own, an heir's or a rollout
  beneficiary's from the day they received them. One declared on a class goes to that class; one on no class goes to the
  class the person holds at the closing where they hold one, and is otherwise shared over the classes they held that day
  (Conventions); what was received on a class they no longer hold at the closing wasn't received on the shares it
  cancels. A death's deemed disposition of a person's shares places them the same way, on the classes held at the death
  (`DividendsOnClasses`, docs/model/shares-at-death.md). With a freeze in effect, its classes are the wind-up's: each
  class's shares the freeze left as entered, the frozen shares and the growth shares, each at its own cost (the frozen
  shares the cost of the shares exchanged for them, s. 86(1)(b), less what redemptions took; the growth shares what was
  paid for them; a class's the rest of its cost, with what s. 40(3.6)(b) added). A holder dead before the closing's year
  is their heir there too, holding their shares at the cost they had. For the freezor who exchanged them, the frozen
  shares are the shares they were exchanged for (s. 112(7)); an heir, who exchanged nothing and received none of the old
  shares' dividends, counts none of them: those shares' dividends, before the plan or in its years before the freeze,
  count on them, all of them (the frozen shares the only new shares given), and what they take off the loss is no more
  than those shares' cost ((7)(b), `capital.ShareLoss`). A dividend on the frozen shares counts for whoever received it
  on them, the freezor or their heir (s. 112(3)(a): every dividend the holder received on the share), an heir holding
  their own frozen shares and the dead freezor's as one holding. The household's dividends on the frozen shares and on
  the new ones (a redeeming freeze's classes of its own) count on them; one since the freeze on a class the freeze froze
  part of goes on the frozen shares and the others by their parts of it, but a redeeming freeze's, declared on the
  class, on the others alone; on no class, the new shares count among those held from the freeze's day. On the frozen
  shares, share by share: each dividend was received on the frozen shares held that day (after the day's redemptions),
  and those left at the closing take their part of those (what's left at the closing over what was left that day, all of
  them before the first redemption, the old shares' dividends and (7)(b)'s cost among them). A redemption's own s. 84(3)
  dividend was received on the shares it redeemed, none on those left: it comes off the day's dividends on the frozen
  shares or on no class it was paid and typed with, each kind by its part. A freeze's redemption (s. 84(3)) takes (3)(a)
  on the shares it redeems: their loss, the paid-up capital returned less their cost, less the lesser of the capital
  dividends received on them and the loss less the taxable ones, those being the redemption's own dividend (received on
  them, s. 84(3)(b)), each kind by its part of the day's dividends it was typed with, and the redeemed shares' part, by
  their value, of the dividends before the plan on the shares exchanged for them (s. 112(7), the freezor's own, no more
  than that part of those shares' cost), of the plan's dividends in its years before the freeze on those shares (as a
  closing counts them, s. 112(7)), and of the ordinary dividends on the frozen shares since the freeze that the holder
  received and earlier redemptions didn't take: those declared on them, and the frozen shares' part of one on no class
  (a dividend income the plan schedules, a payment on no class past the room) by the shares held that day (Conventions).
  Where the year pays taxable some of the day's capital dividends the redemption was paid with (s. 83(2)(a), the year's
  retype), (3)(a) reads its dividend as retyped: its share of what moved, by its capital among the day's dividends as
  the household's books share it, and its loss is reassessed with the year's return; an ordinary dividend paid with it
  on the frozen shares left, or its part on them on no class, moves on them alike. Where s. 40(3.6) denies the loss, it
  denies the loss (3)(a) leaves and adds that to the cost of the shares left ((b): the loss "determined without
  reference to paragraph 40(2)(g) and this subsection", s. 112(3) applied); a retype settles the corporation's year of
  redemptions again in order (each affiliated or not as found then): the retyped one's loss grows and what s. 40(3.6)(b)
  adds of it goes on the shares left right after it, so a later redemption that year takes its part of that cost, its
  own gain or loss and what it adds moving with it, each person's gains reassessed with the year's return. Every
  dividend a person receives on their shares is a qualified dividend (s. 112(6.1): (a) one not received under s. 84(3);
  (b)(i) one received under it by the individual holding the share), so s. 112(3.01) leaves a capital dividend out of
  (3)(a)(i), at a closing and at a redemption alike (`PersonsExcludedDividends`), where (a) the person and those not at
  arm's length with them held 5% or less of each class of its shares when it was received, as the plan has its holders
  that day, and (b) the person owned their shares throughout the 365 days before the disposition. Their circle is the
  one conventions.md reads (s. 251(1)): the individuals related to them (`LifeEvents.isRelatedOn`), a corporation whose
  persons not at arm's length have them (`Associations.notAtArmsLengthPersonsOn`), and a trust they, or any of these (a
  corporation they control, another such trust), are a beneficiary of ((b): "the taxpayer, or any person not dealing at
  arm's length with the taxpayer"). For (b), the shares are owned from the day the person last acquired any of its
  shares as the plan has them (an heir the day after the death, a rollout's beneficiary its day, a freeze's new shares
  its day; the frozen shares are those exchanged for them, s. 112(7)), else from the latest `ownedSince` of their
  holdings at the plan's start (one not given, the plan's start: a convention, as for a corporate holder, whose
  holdings' `ownedSince` it reads alike, share by share). The dividends before the plan are given whole
  (`capitalDividendsReceivedBefore`, a corporate holder's `dividendsReceivedBefore`) and come without their days: (3.01)
  leaves them all out where (b) holds at the disposition and (a) holds on the plan's holders at its start, the plan
  having none before (a convention: what the plan knows of the holders then; a corporate holder's go to the calculator's
  wind-up as one dividend with that day's facts, dated the day its shares were acquired, which (b) reads). A death takes
  them, the plan's and the opening's, as a closing does: a redemption's own s. 84(3) dividend off the day's as received,
  then the capital (3.01) leaves out. A household's own corporation's shares are held by the household, so (a) almost
  always fails.
- **Taxable capital (Schedule 33)**: computed by the corporate tax calculator from the year-end balance sheet. Each year
  updates capital stock (line 103) by the stated capital redemptions deducted (Stated capital, below) and what a
  freeze's new shares were subscribed for, retained earnings/deficit (lines 104/122) by the change in net assets net of
  capital-stock changes (investments valued at fair market value; its bank debts' principal repaid added back, since net
  assets leave the debts out), loans and advances (line 108) by the change in shareholder loans and inter-corporate loan
  principal payable and less its bank debts' principal repaid (`s. 181.2(3)(c)`; the debts taken as on that line of a
  given opening balance sheet), other indebtedness (line 111) by unpaid inter-corporate interest past 365 days
  (`s. 181.2(3)(f)`), loans and advances to other corporations (line 402) by inter-corporate loan principal receivable
  (`s. 181.2(4)(b)`), and investment allowance lines (401, 403, 404) by the change in qualifying investment holdings. If
  no opening `balanceSheet` is given, `opening.taxableCapital` (line 690) is used to derive the opening balance sheet,
  its bank debts' opening balances on line 108.

## Dividends and pools

- **Pool typing and order**: funding dividends draw from pools in the order listed (`CAPITAL_DIVIDEND_ACCOUNT`,
  `GENERAL_RATE_INCOME_POOL`, `ERDTOH`, `NERDTOH`, `NON_ELIGIBLE`; default: CDA, GRIP, then non-eligible), each sized by
  what the law measures the year's dividends against, less earlier dividends of the year (the pools' room, below);
  income-target top-ups draw taxable pools after shortfall draws. Each dividend is typed once when paid (ss. 83(2),
  89(14)); same-day top-ups are typed before settlement draws.

- **The pools' room**, read pool by pool:

  - GRIP: the year-end pool. s. 89(1) "excessive eligible dividend designation" (a) is "(A - B) × C/A", A "the total of
    all amounts each of which is the amount of an eligible dividend paid by the corporation in the taxation year", B
    "the greater of nil and the corporation's general rate income pool at the end of the taxation year". Paragraph (b),
    for a corporation that isn't a CCPC, measures instead against the low rate income pool "at that time", the
    dividend's: the contrast settles that (a)'s pool is the one at the year's end, not on the dividend's day. s. 89(1)
    "general rate income pool" is "A – B": A is "C + D + E + F – G", determined "before taking into consideration the
    specified future tax consequences for the particular taxation year" (so a later year's loss carried back into the
    year doesn't lower it), C the pool at the end of the preceding year, D "the corporation's general rate factor for
    the particular taxation year multiplied by its adjusted taxable income for the particular taxation year", E the
    eligible dividends received in it, and G the eligible dividends paid "in its preceding taxation year" less their
    excessive designations; B is "H × (I – J)", the general rate factor times what the year's own loss carried back took
    off the three preceding years' full rate taxable incomes (Schedule 53 line 560). Both are known at the year's end,
    so the room doesn't move with a later year. The year's own eligible dividends come off next year's pool (G), never
    the year's: a dividend paid on any day of the year has the year's additions as room, its income through the year's
    end included; only past the year-end pool is there an excessive designation, taxed under s. 185.1(1) ("20% of the
    excessive eligible dividend designation") unless elected a separate taxable dividend under s. 185.1(2).
  - ERDTOH and NERDTOH: the year-end accounts. s. 129(1)(a) refunds "in respect of taxable dividends paid by the
    corporation on shares of its capital stock in the year" the lesser of "38 1/3% of the total of all eligible
    dividends paid by it in the year" and "its eligible refundable dividend tax on hand at the end of the year" (and the
    same of non-eligible dividends and the NERDTOH, (ii)(A), the excess recovering the ERDTOH, (ii)(B)). s. 129(4) makes
    each account at the end of the year the year's Part IV tax (for the NERDTOH, (a), the refundable portion of Part I
    tax too) plus last year's closing, less last year's refund out of it: the ERDTOH's (c) takes off both the part
    "determined, for its preceding taxation year, under (i) subparagraph (1)(a)(i), and (ii) clause (1)(a)(ii)(B)", the
    NERDTOH's (d) only the part under "clause (1)(a)(ii)(A)". The year's own refund comes off next year's account. The
    ERDTOH's (a)(ii) takes the Part IV tax on dividends from a connected corporation only "to the extent that such
    dividends caused a dividend refund to those corporations from their eligible refundable dividend tax on hand": a
    holding corporation's account depends on its payer's refund, so a chain of the plan's corporations settles over the
    plan's runs (below).
  - CDA: immediately before each dividend. s. 83(2)(a) deems the dividend "a capital dividend to the extent of the
    corporation's capital dividend account immediately before the particular time" (the time it becomes payable), s.
    184(2) taxing the rest ("3/5 of the excess"); s. 89(1) "capital dividend account" counts what arose "in the period
    beginning at the beginning of its first taxation year ... and ending immediately before the particular time". So the
    CDA's room is by day (Daily CDA quoting, below).

  The GRIP and RDTOH tranches are sized by their year-end figures: the opening (the last return's, less last year's
  eligible dividends and refund) plus the year's additions as the last run of the plan's corporate tax calculator worked
  them (`CorporateTax.gripAddedBeforeDividends`: Schedule 53's additions less line 560; each RDTOH's additions, T2 lines
  530 and 545 less their openings), added to the run's own opening, the opening alone in the first run. The plan runs
  again with the new figure only where a run's year-end figure moved by more than a dollar (the lines are whole dollars)
  from the one its dividends were sized by and the next run would type a dividend differently: a rise where the year's
  dividends took all the room (within a dollar) and one was typed past it (a class dividend out of the pool takes it
  whole; a draw past the GRIP or, the GRIP not drawn on, the ERDTOH was paid non-eligible; a draw past the NERDTOH,
  where a pool of another type follows it, was paid eligible or capital), or a fall below what the year's eligible
  dividends, or a class dividend out of an RDTOH, paid. A pool its dividends left room in, a rise no draw wanted more
  of, and an RDTOH's fall only the refund reads (the calculator caps the refund at the year-end account, s. 129(1)(a))
  run nothing again. A run of the plan for a year whose additions depend on the plan's own dividends (a holding
  corporation's Part IV tax and eligible dividends received from a corporation of the plan) settles as the other rounds
  do. Planning within the opening GRIP (a margin against the year's income falling short) is not what the law asks: the
  year's income is the projection's own, and an eligible dividend past the year-end GRIP is still elected away
  (Excessive elections, below).

- **Daily CDA quoting and retyping**: CDA additions are payable as capital dividends from the day they arise (s.
  83(2)(a)). For non-closing corporations, funding draws quote the day's CDA immediately before the dividend (including
  same-day funding sales and gains). If the settled corporate year still finds a drawn capital dividend past CDA, the
  excess is retyped as taxable (eligible up to the GRIP's room past the year's eligible dividends within it, at the
  cent, none in a year whose eligible designations s. 89(1) (c) makes excessive; else non-eligible) and recipients'
  returns are reassessed (if a quote still disagrees after retyping, the plan re-runs and warns `CDA_QUOTE_DISAGREED`).
  The retyped dividend is income of the year it was paid in (s. 184(3)(c), (d)(ii): each holder is deemed to have
  received the separate taxable dividend when the original became payable), also where the corporation's year closes in
  the household's next year (a year end other than December 31): that earlier year's return is reported as reassessed,
  the dividend on it, as a year's own retype is, and the tax it adds is paid with the next balance. The alternative, the
  earlier year's return left as filed with the tax alone shown later, would have the row's return disagree with its
  funding dividends and with every other rework's reporting.

- **A December 31 inside a taxation year** (a year end other than December 31): the household's year ends with the
  corporation's year open, and what reads the corporations that day (net worth, a death's shares under s. 70(5), a
  freeze's and TOSI's and association's values, a trust's holdings) takes it as valued then: its run through December
  31, less the tax its open year owes on it as the corporate tax calculator works a taxation year from the open year's
  first day to December 31, less the instalments it paid by then, and less what of its last year's tax isn't paid yet
  that day (a year ending in the months before it). A valuation, never filed, as a wind-up's value at a death is: no
  return, no pools moved, no loss carried back (a loss of those months stays carried forward in the valuation), no gains
  realized on purpose (the policy's are its real year end's), no balance sheet for next year's business limit. Its
  accounts are grown through December 31 as a year ending that day grows them, and it owes of its payroll what a year
  ending that day would after it: the remittances of its pays through December 31 due later, and the Employer Health Tax
  its December 31 books less the instalments paid by then. The alternatives were its net assets less last run's tax for
  the open year prorated by days (no calculator call, not a figure the law gives) and its net assets at its last year
  end (up to eleven months old); the owner chose the valuation (2026-12-03). The valuation is asked as a taxation year
  ending December 31, the corporation's second ending in that calendar year (its last year ended in it, s. 249(1.1)),
  and reads what the law gives such a year: the open year's opening for its pools, losses and instalment bases, but for
  s. 125(5.1)'s grinds (and s. 248(1) "balance-due day" (d)(i)(C)(II)) its taxation years that ended in the calendar
  year before, never its last return's, which ended in the same one (`opening.precedingCalendarYear`,
  docs/model/corporate-tax.md, A second taxation year ending in the calendar year): the figures of the return its year
  closed last opened from. Associated in the open year, it is valued in its group as that year has it, each member not
  itself valued an outside associate at the percentage of the business limit its return for the year ending in the
  calendar year filed (the last agreement filed, the return as it stands; the open year's own, the next calendar year's,
  isn't yet) with its figures for the grinds as that year opened with them (its years that ended in the calendar year
  before); the members valued share what those percentages leave, over the valued year's days, each with no more than
  its year closed in the calendar year was allocated where it was associated then with a corporation it is associated
  with in the open year (s. 125(5)(a), `firstYearBusinessLimit`: that return's Schedule 23 column 6 as it stands). The
  alternatives for an open associated year's valuation were an equal split or an agreement solved on the open year's
  figures so far; the owner confirmed the last filed agreement's percentages (keeping the associates' filed returns
  untouched). Wound up the day after, the same year ends on the wind-up's day, in the next calendar year, the first to
  end in it: its last return's figures are then the preceding calendar year's and no earlier year's limit applies. A
  convention: no agreement is filed for a year that doesn't end. The response's row stays the year that ended in the
  calendar year (s. 249(1.1)); the household's spending and a trust's receipts read the flows dated in the calendar
  year, the closed year's and the open year's through December 31.

- **A death with a taxation year open**: the plan's deaths fall on December 31 (docs/model/README.md, Scope), so the
  shares are valued from the corporation as valued that day. A death by itself ends no taxation year: s. 249(4) ends one
  only where control is acquired, which the plan refuses with such a year end (docs/model/README.md, Scope). Wound up
  the day after, its last taxation year is therefore the open one, from the day after its last year end to the wind-up's
  day (s. 249(1)(a); T4012, line 078): the open year's income and dividends from the opening its last return left, its
  business limit and rates over that year's days, and the wind-up of what it holds, where a December 31 corporation's
  last year is the wind-up's day alone.

- **Excessive elections**: declared capital or eligible dividends exceeding CDA or year-end GRIP are automatically
  elected as separate non-eligible taxable dividends under ss. 184(3) and 185.1(2) (so no Part III or Part III.1 tax is
  paid in a settled plan; if payment rounds exhaust first, `CAPITAL_DIVIDENDS_PAST_CDA_NOT_ELECTED` warns). A capital
  dividend that is only past CDA as first filed and falls back within CDA after a next-January superficial-loss rework
  is not elected, and the rework reverses the initial Part III tax.

- **Pool class dividends**: a class dividend may pay out of a named pool (`CAPITAL_DIVIDEND_ACCOUNT`,
  `GENERAL_RATE_INCOME_POOL`, `ERDTOH`, `NERDTOH`) based on the pools' room (above), spread across the year's payments
  and shared by shareholdings (not available on classes held by dependants).

- **Household draw cap**: total household draws (dividends plus on-demand shareholder loan repayments) in a year are
  capped at opening net assets (less opening `taxOwing`, `partIIITaxOwing` and `unpaidInstalments`), and further reduced
  if corporate obligations or OBCA s. 38(3) solvency would be breached.

- **A trust's payouts to a corporation** (a corporation of the plan named as a beneficiary of a family trust,
  docs/model/trusts.md): what the trust pays it of a payer's dividends goes into its cash-flow account on the payout's
  day, the trust's receipt's (`CorporateFlow.FromTrust`): its income part a taxable dividend of the payer's type, among
  its dividends received, the rest (s. 75(2)'s part, what passes the trust's income) cash with no income, as is all of
  it in a year it closes before December 31. Its return has a Schedule 3 row per trust, payer and the payer's
  shareholdings on the day, designated by the trust (`designatedByTrustId`, docs/model/corporate-tax.md), with its safe
  income as a holder's (Safe income on hand, below). The trust holding the payer's shares, the payer runs first
  (`OwnershipGraph.payersFirst()`, a payer before every corporation its trusts pay; docs/model/trusts.md, Decisions, 3),
  and each of the corporations' year rounds gives each beneficiary what the trusts' T3s pay it of the dividends the
  round's runs paid them (docs/architecture.md, The CDA in step). A funding draw on a class the trust holds pays the
  beneficiary its part on the draw's day, the household drawing enough for its own part (the corporation's leaving it,
  as a dependant's does). Association reads it as the trust's beneficiary while it exists (s. 256(1.2)(f),
  docs/model/association.md), so the trust is among its persons not at arm's length (s. 251(1)(b)) for s. 186(2).

- **A trust's year-end payout to a corporation**: a corporation named as a beneficiary of a plan's trust is paid its
  part of the trust's investments' income on December 31 into its cash-flow account
  (`CorporateFlow.FromTrustInvestments`, docs/model/trusts.md): the interest its investment income, the dividends a
  Schedule 3 row from the trust's investments, the gains its capital gain and CDA, the rest cash with no income
  (docs/model/corporate-tax.md). The plan's rounds run again until the trusts pay it what the year ran with
  (`TRUST_PAYOUTS_UNSETTLED` otherwise).

- **Multi-holder classes and trusts**: a funding dividend is declared on a single share class and paid pro rata to every
  holder of that class on the dividend's day (OBCA s. 22(6)): corporate and trust holders receive their share as
  dividends, while a dependant's share leaves the plan with a warning (`DEPENDANT_DIVIDENDS`). Where a trust holds part
  of the class, the dividend is sized so the taxpayers' direct share plus what the trust pays the household on the day
  meets the shortfall, respecting every taxpayer's (and attributed contributor's) income ceiling (docs/model/trusts.md).
  Where taxpayers share a class, shortfalls are levelled across classes by each class's lowest TOSI-free taxpayer's
  income so far.

## Shareholders

- **An earlier estate's shares redeemed**: a corporation an earlier death's estate holds part of redeems the estate's
  shares the day after the year of the death (s. 84(3); docs/model/shares-at-death.md, In the projection), its first
  payment of the year (`CorporateFlow.EstateRedemption`), paid from its cash-flow account, its other cash, then its
  investments by value, what nothing funds a shortfall warned as `ESTATE_REDEMPTION_SHORT`; its parts booked as the
  calculator gave them: the paid-up capital returned (the whole of the shares' cancelled from the class, Schedule 33
  line 103), the capital part off the CDA (its T2054, the s. 184(3) excess a separate non-eligible dividend), the
  eligible part designated, the taxable parts in the year's dividend refund (s. 129(1)(a)). From the day the holders
  left hold it alone (`Shareholders.redeemed`: each class's paid-up capital less the redeemed shares', a freeze's new
  shares the estate held gone too), and its control and association are theirs (s. 256(1)): association, TOSI and the
  funding read the plan's redemptions from the start (`SharesAtDeaths.redeemedIn`,
  corporations/association-after-earlier-estate-redemption), the run's own holders from the round that pays it; a dead
  freezor's frozen shares redeemed so close their slot at nil (`FreezeRedemptionTracker`), no later payment redeeming
  them again.
- **Remaining property**: each share class's `remainingProperty` right (OBCA s. 22(3)(b)) feeds every wind-up (closing,
  freeze, and death); if omitted on all classes, the corporate tax calculator's default applies
  (docs/model/corporate-tax.md). A freeze's new growth class always carries the right. A dependant's part of a closing's
  payout leaves the plan, its dividends with a warning (`DEPENDANT_DIVIDENDS`), as a funding dividend's do.
- **Shareholder loans (owed to shareholder)**: reimbursed personal expenses are repaid tax-free either `SCHEDULED` after
  year end or `ON_DEMAND` in the drawdown order, sharing the corporation's annual draw cap (scheduled first; unpaid
  amounts warn `SHAREHOLDER_LOAN_NOT_REPAID`). Everything about a loan is by its corporation's taxation year, whatever
  day it ends on: the ledger is credited with the year's reimbursed expenses and debited with its repayments at its
  close; a `SCHEDULED` loan repays a year end's credits `afterMonths` after that year end (the field's own words, "the
  corporation's year end"; the alternative was counting from December 31, which would repay a credit the ledger hasn't
  posted; the owner confirmed counting from the corporation's own year end); what a loan can still draw on a day is its
  ledger as the taxation year holding the day began less the repayments dated in that year, out of what the corporation
  could repay as that year began; and what a loan couldn't repay is warned of in the row of the taxation year its day
  falls in. A planner's convention throughout (no provision times the repayment of a shareholder's credit). For a year
  end other than December 31, year-start decisions that fall after a mid-calendar-year close not yet run (`SCHEDULED`
  repayments and death calls) are sized from the last run's close (`LastRunPools.openingOf`), falling back to the live
  state on the first run and rerunning until settled. At a shareholder's death, the loan is called into their account
  within the cap, with any remainder passing under the will and repaid on schedule to heirs (or leaving the household if
  the estate leaves). At corporate closing, remaining shareholder loans are repaid pro rata ahead of the wind-up
  distribution.
- **Corporate debts** (`debts`: `LINE_OF_CREDIT`, `PORTFOLIO_LINE_OF_CREDIT`, `HELOC`, `LOAN`) follow the same
  amortization and interest-only schedule as household debts (`planning.debt`), paid from the corporation's cash-flow
  account until paid off or the corporation closes. Closing balances reduce `netAssets` and are reported on
  `CorporateYear.debts`. When `interestDeductible` is true (ITA s. 20(1)(c)(i)), only the interest paid (never
  principal) is deducted from business income or investment income (`deductibleFrom`; empty: business income while its
  business runs, else investment income). A portfolio line of credit may name the corporation's non-registered
  investment account in `securedByAccountId`.
- **Inter-corporate loans** (`interCorporateLoans`): scheduled loans between two plan corporations (`lenderId`,
  `borrowerId`). Undated `advances` and `interestOwingAtStart` (the lender's income of the year it accrued in under
  `s. 12(3)`, never again when paid) establish opening balances; dated `advances` move cash from lender to borrower on
  their date, and scheduled `repayments` (capped at lent principal plus prior unpaid interest paid FIFO first) move cash
  back from borrower to lender. Simple daily interest accrues on actual principal (`yearInterest`: each day's principal
  times the rate, summed and divided by the year's days, rounded at the cent) and settles on December 31 (or corporate
  closing / wind-up date); the accrued interest enters lender income (`s. 12(1)(c)`, `12(3)`) and borrower deduction
  (`s. 20(1)(c)(i)`, when `interestDeductible`, from `deductibleFrom` or active business income while its business runs,
  else investment income). Where `interestDeductible` resolves to `BUSINESS_INCOME`, lender and borrower share a
  non-blank associated group, and borrower is neither a specified investment business nor a personal services business,
  `CorporateTaxRequests` emits `fromAssociatedCorporations` (`s. 129(6)`, Schedule 7) converting the interest into
  lender active business income. Cash-flow shortfalls leave principal or unpaid interest outstanding (`FixedPoint`
  reconciles up to 100 rounds, warning `CORPORATE_TAX_NOT_SETTLED` if unsettled), with unpaid interest over 365 days
  entering Schedule 33 line `111`. Upstream 0% loans (such as subsidiary to parent) accrue no interest and trigger no
  `s. 15(2)` / `80.4(2)` / `15(9)` shareholder benefit. At borrower closing (actual `closes` date clamped to any wind-up
  `endsOn`), accrued interest and principal settle pro rata with `ShareholderLoanAccount`s ahead of equity payouts
  (`OBCA s. 221(1)`) and reduce dividend solvency room (`OBCA s. 38(3)`); if the lender closes first, the borrower
  settles on the lender's closing day, and an earlier-death January 1 dissolution settles on `findLastDay` (December 31
  of the death year) before `ShareValues` winds the corporation up. Any unpaid closing balance warns
  `INTER_CORPORATE_LOAN_NOT_REPAID` and zeroes out uncollectible balances from closing `netAssets` and Schedule 33. The
  loan runs by calendar year (its yearly row the calendar year's, its interest settled December 31) and each side takes
  it by its own taxation year (`InterCorporateLoanBook`), whatever day that ends: the interest accrues by day, and the
  lender includes what accrued in its year's days, paid or not (s. 12(3): "accrues to it to the end of the year";
  interest is paid only on what has accrued, so what's received by a year end never runs ahead of it), the borrower
  deducts the same for its year (s. 20(1)(c), "depending on the method regularly followed": accrual, a planner's
  convention), and s. 129(6)'s deductible portion is the lender's year's interest that the borrower deducts from its
  business ("would otherwise be included in computing the income of the recipient corporation for the particular year",
  associated in the lender's year). A calendar year's interest is rounded once; a taxation year takes what accrued to
  its end less what accrued before its start, each rounded at the cent, so the parts add up to the year's and a December
  31 year takes all of it: a June 30 lender's year ending June 30, 2026 includes January to June 2026's interest, its
  next year the rest of 2026's and January to June 2027's. The taxation year that includes the start takes its days
  before the start too, interest that accrued in it and wasn't included in a preceding year (s. 12(3)), the borrower's
  the same (s. 20(1)(c)), and s. 129(6) reads it as it reads the rest (Conventions, Interest before the start): a June
  30 lender in a plan starting March 1, 2026 includes July 2025 to June 2026's interest in its year ending June 30,
  2026, a December 31 one January to December 2026's. A taxation year ending before the start takes none (the
  opening's). Each balance sheet is at its own year end: the principal then (line 402 or 108, s. 181.2(4)(b)), the
  interest accrued and unpaid then, and of it what has been owing more than 365 days before the year end (line 111, s.
  181.2(3)(f)), a year's interest owing from its December 31. The loan's cash goes to each side's taxation year by date:
  a year ending June 30 pays or receives the December 31 settlement in the year beginning the July 1 before it, and an
  advance or repayment in the year holding its day. What a payer actually paid (the lender an advance, the borrower
  interest or a repayment) is known when its taxation year holding the day closes; until then the loan runs as asked (or
  as the plan's last run settled it), the other side's year and the calendar year's row with it. Where a payer pays
  otherwise than an earlier closed year or committed calendar year assumed, the settled payments are recorded in
  `LastRunPools` and the plan runs again until both sides agree (including loans settled on a closing across differing
  year ends). Every year ending December 31, one cohort's rounds reconcile the whole calendar year before its row is
  committed, and a shortfall leaves the balance owing as above. The s. 129(6) portion needs nothing of the borrower's
  return: what the borrower deducts it from is the loan's `deductibleFrom`, or else the borrower's own business running
  or not on the settlement day. Unmodelled inter-corporate loan rules: see docs/model/README.md, Scope.
- **Safe income on hand** (ss. 55(2), 55(2.1)(c)): when `openingSafeIncome` is set, the projection gives it to the
  corporate tax calculator as the first year's `openingSafeIncome` and each later year's as the year before's
  `safeIncomeOnHand.closing`: the calculator keeps the account, gives each corporate holder its part and applies s.
  55(2) to its intercorporate taxable dividends (docs/model/corporate-tax.md, Safe income on hand), none of the Part IV
  refunded in the series (the projection gives no `partIVRefundedInTheSeries`). Where the payer's account gives a holder
  a part, the holder's rows are a row a day (`receivedOn`, the dividends' day), so each day's s. 55(2)(c) gain enters
  the holder's capital dividend account that day (Folio S3-F2-C1 ¶1.31.1); a trust's designated dividends (s. 104(19):
  received on the trust's share) stay one row, their gain at the year's end. A payer winding up in the year gives none.
  Omitting `openingSafeIncome` disables safe-income enforcement.
- **Amounts due from shareholders** (`DUE_FROM_SHAREHOLDER`; docs/model/shareholder-debts.md): tracked by lending year
  with cash repayments applied FIFO (CRA Folio S3-F1-C1 ¶1.81) and `partOfASeries` repayments (s. 15(2.6)) requiring
  replacement series borrowings before death, closing, or plan end. Parts lent during the plan move cash on their date;
  parts still owed past their s. 15(2.6) window are included in T1 line 13000 in the lending year (s. 15(2)), while
  parts repaid in time bear a prescribed-rate interest benefit (s. 80.4(2)) reduced by `interestPaid` within 30 days of
  year end (corporate investment interest income under s. 12(3), "any interest on a debt obligation ... that accrues to
  it to the end of the year, or becomes receivable or is received by it before the end of the year": at each of the
  corporation's own year ends before it's paid, what accrued to it less what an earlier year included, the interest for
  a calendar year accruing evenly over its days, a planner's convention since the plan gives the amount paid, not its
  rate; the rest the day paid; non-deductible to the borrower). Repayments of included loans are deducted under s.
  20(1)(j) (T1 line 23200); `setOffAgainst` settles from the corresponding salary or dividend account. Any remaining
  balance is repaid on the borrower's death or corporate closing. The receivable counts in corporate net assets and
  reduces household net worth.
- **Corporate attribution** (s. 74.4; docs/model/corporate-attribution.md): applies to `transfers` (entered where a main
  purpose is to benefit a designated person), estate freezes (treated as a transfer on January 1), and shareholder loans
  flagged `mainPurposeToBenefitDesignatedPerson`. Each year the projection passes the outstanding amounts (reduced by
  freeze redemptions or loan repayments), designated-person periods, specified-shareholder holdings (including through
  trusts and corporations), `smallBusinessCorporation` status, and grossed-up offsetting dividends (ss. 74.4(2)(f), (g))
  to the corporate attribution calculator and books the deemed interest on T1 line 12100.

### TOSI

- Private-corporation dividends to adult family members are tested each year by the TOSI calculator (docs/model/tosi.md)
  using the plan's facts: `hoursWorked` (excluded business), `excludedSharesFacts` and share votes/value (excluded
  shares), `specifiedInvestmentBusiness`, spouse 65+ / deceased-spouse exclusions, and whether any related business
  operates in the year (falling back to `activeInBusiness` and `tosiExcluded` declarations when detailed facts are
  omitted). From a freeze's year on, frozen and growth share values reflect the run's valuations.
- Funding draws and income-target fills skip shareholders who are not free of TOSI for the year; a fixed dividend in a
  TOSI year is taxed as split income with a `TOSI` warning.

## Freezes

- An estate freeze (`freeze`) takes effect on the first January 1 on or after `freezes` (s. 86): taxpayers' growth
  shares exchange tax-free for preferred shares redeemable for the appraised value (or prior year-end wind-up value),
  inheriting the exchanged growth shares' paid-up capital (s. 86(2.1)(a)) and adjusted cost base (s. 86(1)(b)), and new
  common shares take future growth (with `remainingProperty`). What each subscriber pays for the new shares (their
  `adjustedCostBase`, the class's paid-up capital) goes into the corporation's cash on the freeze's day: from the
  household's cash-flow account where the subscriber is a taxpayer then living, a bill as any other; from outside the
  plan otherwise (Conventions).
- In a `WASTING` freeze (default when `freezePayouts` is omitted), household payments from the corporation redeem each
  freezor's preferred shares up to `redeemUpTo` or down to `keepFrozen` (when either bound is set, amounts beyond the
  room are ordinary dividends on the preferred shares and are not flagged; in a pure `WASTING` freeze without those
  bounds, cumulative payments exceeding total frozen value emit `FREEZE_OVERDRAWN`). A year at a time, each freezor's
  payments redeem their own shares; the rest (another's, or a freezor's past their own) redeem only those of a freezor
  who died before the year: a payment to someone holding none of a living freezor's frozen shares redeems nothing (s.
  84(3) needs shares redeemed), so it is a dividend, and the frozen class's redemption value falls only by what was
  redeemed (`Freezes.wasted`, as the redemptions, `FreezeRedemptionTracker`). Each redemption prorates the frozen
  class's remaining paid-up capital (and, apart, its stated capital, Stated capital above) across total remaining frozen
  value (taking all of it on a full-class redemption): under s. 84(3), only the cash paid exceeding the paid-up capital
  is a deemed dividend (drawing from CDA, GRIP, ERDTOH, NERDTOH, or non-eligible per pool order), while the remaining
  cash (up to paid-up capital) is returned tax-free (`paidUpCapitalReturned`) without reducing GRIP, RDTOH, or OBCA s.
  38(3) stated-capital headroom beyond the stated-capital deduction itself. Proceeds of disposition equal the cash paid
  minus the s. 84(3) deemed dividend (s. 54 "proceeds of disposition" (j) = tax-free PUC returned), producing a capital
  gain or loss against prorated adjusted cost base (averaged with any spousal-rollover shares under s. 47(1)). A dead
  freezor's frozen shares the spouse took at a first death the shares at death calculator was asked about (an election,
  s. 70(6.2), or a spouse not resident) are redeemed against the cost the spouse took them at (its `recipientCost`, s.
  70(5)(b), 70(6)(d)), the redemptions after the death counting against it (the slot's `costBaseRemoved` restarting at
  the death; in the death year the slot can be redeemed after the death too, against that cost;
  docs/model/shares-at-death.md, In the projection). Any redemption loss while the freezor remains affiliated with the
  corporation immediately after the redemption (including through voting control or a spouse under s. 251.1) is denied
  under s. 40(3.6)(a) and added back under s. 40(3.6)(b) across the freezor's remaining shares (frozen and new common)
  in proportion to fair market value. Returned PUC does not reduce corporate attribution offsets under s. 74.4(2)(f)
  beyond reducing the outstanding transfer value by the full cash paid; s. 84(3) deemed dividends do not qualify under
  s. 74.4(2)(f).
- In a `CLASSIC` freeze, preferred shares stay at their frozen value until death and household funding dividends to a
  living freezor are capped at `dividendRate` of their frozen value per year (heirs share a deceased freezor's cap);
  fixed dividend incomes are unaffected.
- Issuing new shares to a spouse, minor child, or family trust triggers the corporate attribution rule (above), with
  trust beneficiaries counted for specified-shareholder status (s. 248(1)(e), unless s. 74.4(4)) and TOSI related
  business (docs/model/trusts.md). New shares held by dependants or a family trust are excluded from the freezors'
  estates at death.

## Conventions

- **Funding class selection**: a taxpayer's funding dividends are declared on the class they hold where household
  taxpayers own the largest share (minimizing leakage outside the household), breaking ties by most shares held, then
  first listed.
- **TOSI class priority**: a share class with any taxpayer holder subject to TOSI is drawn only after all classes whose
  taxpayer holders are TOSI-free; a class with no TOSI-free taxpayer holders is not drawn.
- **Who pays for a freeze's new shares**: a dependant, a trust or someone outside the plan subscribing pays from money
  the plan doesn't hold (a dependant's own, a trust's settlement), so only the corporation's cash moves; the plan has no
  account of theirs to take it from. The alternatives were the household's cash-flow account (as a gift) or a field
  naming the payer; the sum is usually nominal.
- **Interest before the start** (Inter-corporate loans above): a corporation's T2 is its whole taxation year's (s.
  249(1)), so its year that includes the start takes the interest that accrued from that year's first day to the day
  before the start (s. 12(3), 20(1)(c)), as it takes its business income before the start. The plan gives the principal
  owed at the start (the undated advances), the rate and the interest owed and unpaid then (`interestOwingAtStart`), no
  earlier balance, so the principal owed at the start is taken as owed on those days at the loan's rate (a planner's
  convention), each calendar year's days over its own length, rounded at the cent once, deducted from what the
  borrower's business had it the day before the start. Its cash is the opening's, as the business income's before the
  start is: paid before the start (the opening cash holds it), but for what `interestOwingAtStart` says is owing, which
  the year's December 31 settlement pays. So the loan's yearly row, the calendar year's run from the start, leaves it
  out. The alternative was a field for the interest accrued before the start in each side's first year, a fact the
  plan's books would give, but the same figure for a loan whose principal didn't move in those days. A corporation's
  `beforeStart` figures (its business income and expenses of those days, from its books) are given without this
  interest, the borrower's expense and the lender's income alike: the engine adds its own figure to them and can't tell
  whether a given one holds it, so one given with it counts the interest twice (the guide says so at both inputs).
- **Corporate statute**: each corporation is taken as incorporated under its province's business corporations statute
  (OBCA for Ontario); federal (CBCA) incorporation is not modelled separately.
- **A dividend on no class against a loss on the shares**: where a person holding several classes of a closing
  corporation received a dividend the plan declares on no class (a scheduled dividend income, a funding draw on no
  class), s. 112(3)(a) counts it on each class by the person's shares of each that day (frozen shares a redemption had
  redeemed by the day's end not held), each kind at the cent by the largest remainder (conventions.md), at a closing and
  at a freeze's redemption alike: the law reads the dividends received on each share, and the plan doesn't say which
  shares it was paid on. Settled by the coordinator (2026-12-03).
