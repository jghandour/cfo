# Deaths in the plan

## Scope

- Not covered: docs/model/README.md, Scope (CRA recovery under ss. 160 and 160.2, intestacy and other wills, an
  acquisition of control at a death of a corporation whose year doesn't end December 31, the shares passing from an
  estate to no heir but the spouse who takes by the will). Depreciable rental buildings carry their CCA class and UCC to
  the property at death calculator (with s. 70(6)(e) spousal rollover where applicable).
- Every person is taken as having a will that leaves what they hold alone to their spouse (subject to provincial
  revocation on separation, below); the succession law of the deceased's province of residence at death applies to all
  real estate, though a will's effect on land is governed by the law of the place where the land is (SLRA s. 36(1)). A
  will's `estateTrusteeIds` and `giftOverBeneficiaries` (with `outsidePeople`) affect association only
  (docs/model/association.md): property passing to gift-over beneficiaries leaves the household, while the plan's heirs
  still take what passes and the CPP death benefit.

## Rollovers

- What a death does to each asset the deceased held is worked out by the property at death calculator
  (docs/model/property-at-death.md): the projection calls it once per death for registered plans (LIRAs sent as RRSPs,
  LIFs as RRIFs, with the surviving spouse's `birthDate` so the s. 146(2)(b.4) age-71 limit is enforced), once per
  non-registered account or TFSA, and once per death for real estate, supplying who takes each asset and both spouses'
  residence in Canada immediately before the death (no s. 70(6) rollover if either is non-resident).
- Private-corporation shares go to the spouse who takes them by the will at cost (s. 70(6)) where both were resident in
  Canada immediately before the death; where either wasn't, every share goes at its fair market value, and where a
  holding elects a number of a class's shares out of the rollover (`sharesElectedOutOfSpousalRollover`, s. 70(6.2), on a
  holding or a freeze's new shares) those shares do, the rest at cost: the gain on the final return (s. 70(5), line
  13200, its tax the household's and the first death's estate row's `sharesGain`), the spouse's cost of the class from
  the year after the calculator's `recipientCost`, valued and worked by the shares at death calculator
  (docs/model/shares-at-death.md, In the projection, First death). The spouse takes them by the will either way, their
  dividends, funding and TOSI history following them. Accounts and properties elect whole (a flag); shares elect by
  number, each share a property (s. 248(1)).
- Registered retirement accounts roll over tax-free to a surviving spouse's RRSP (only while not over 71 at the end of
  the year, s. 146(2)(b.4)) or RRIF (s. 60(l)); existing RRSPs/LIRAs convert to RRIF/LIF at 71 so a surviving spouse
  over 71 receives the transfer into their RRIF. A spouse with none in the plan receives the balance as their own income
  (a refund of premiums or designated benefit, ss. 146(8.9), 146.3(6.1)), with a warning suggesting an RRSP to receive
  it. With no spouse, balances are income on the final return (ss. 146(8.8), 146.3(6)): an RRSP as RRSP income, a RRIF
  or LIF as other income (line 13000; not pension income under s. 118(7), so no pension credit and no splitting).
- A non-registered or cash account held alone passes to a surviving spouse at cost (s. 70(6)), unless the legal
  representative elects s. 70(5) under s. 70(6.2) on some of its units (each holding's
  `electedOutOfSpousalRolloverShare`, below); a joint account passes by survivorship to the surviving co-owner (at cost
  if the spouse, unless an election deems part or all of the deceased's interest sold at fair market value, the
  survivor's own interest left at its own cost, any gain on units the survivor funded attributed back to the survivor
  under s. 74.2(1); otherwise deemed sold at fair market value for the deceased's interest, s. 70(5)). Either way, the
  account is the heir's alone from the next year, while death-year income and gains stay with the owners. With no
  survivor to take it (including at the last death, where the plan ends), a non-registered account is deemed sold on the
  final return at fair market value.
- The s. 70(6.2) election on an account is made unit by unit. s. 70(6.2) takes "any property" the representative names,
  a property is "property of any kind whatever", a share or a right among them (s. 248(1) "property" (a)), so each unit
  of a security held is a property of its own, and the units of one security are identical, one average cost each (s.
  47(1)). The election is therefore a number of each security's units. The engine takes it as a share of each holding:
  `electedOutOfSpousalRolloverShare` (0 to 1) on a listed `Investment`, or on `SummaryHoldings` (one pooled holding of
  no named security). At the death, that share of the deceased's units of the holding is deemed sold at its value (s.
  70(5)(a)), the gain theirs, and the spouse acquires those units at that value (s. 70(5)(b)); the rest roll over at the
  deceased's cost (s. 70(6)(b), (d)), so the spouse's cost of the holding is the two together. Where any of a deceased's
  holdings elects, each security's cost is first averaged across all of their own accounts (s. 47(1)), so the elected
  units carry the average cost, not one account's. Held jointly, the share applies to the deceased's interest alone
  (their property; the survivor's units aren't disposed of), each holding's elected part at their own cost where they
  keep one. The spouse's units, elected and rolled, then pool with their own identical units at their next acquisition
  or sale, as any acquisition does (s. 47(1)). Each holding's two parts go to the property at death calculator as two
  properties, the elected part with `subsection70_5Elected` (docs/model/property-at-death.md, In the projection).
  Validation refuses a share outside 0 to 1, one in a registered plan (which passes by its own rules, s. 146(8.8),
  146.2), in a corporation's or a trust's holdings (no death to elect at), on an account no taxpayer holds, and in a
  plan with no spouse.
  - Decided (the owner, 2026-12-08): a share of each holding, not a number of units. The plan holds investments as
    dollar balances with no unit count, and its trades and reinvested distributions change a holding after the start, so
    a number of units given at the start can't name what's held at the death; a share of what's held then is a number of
    identical units (s. 47(1)). Rejected: a unit count added to investments and carried through every trade (a large
    change to all of the investment bookkeeping, `planning.investment`, for what a share already expresses); an amount
    of fair market value elected (whole units don't divide by dollars, and the value at the death isn't known when the
    plan is written). Electing all of an account's units is a share of 1 on each of its holdings.
- A TFSA passes tax-free to a surviving spouse without using their room (as successor holder or exempt beneficiary
  contribution, RC240) and is theirs from the next year; with no surviving spouse it stays in the estate untaxed.

## The estate

- Each death's estate (`estates`) groups what the deceased held by `passesBy` (defaults: `OUTSIDE_ESTATE` for registered
  plans and TFSAs, `PRIMARY_WILL` otherwise), valued before anything passes. At a first death, property held jointly
  with the survivor passes outside the estate; at the last death, everything the household holds is included. Probate is
  calculated on the `PRIMARY_WILL` share (docs/model/probate.md): at a first death it is paid from the cash-flow account
  on the application date (`probateAppliedDaysAfterDeath` days after the death, default 1: the day after it, January 1
  of the next year for a death on December 31, and December 31 when it is 0); at the last death it comes off
  `afterTaxEstate`.
- A net tax refund owed to the deceased on the final return (including loss carry-backs, net of balances owing and
  share-related tax) is included in the estate's primary-will value (`refund`; Estate Administration Tax Act, 1998 s.
  1(1)). At a first death, the extra probate it adds is paid from the cash-flow account when the refund settles.
- A life insurance death benefit paid to a named beneficiary (or policy owner) is not the deceased's property and is
  excluded from the estate, even if deposited into an account the deceased held. A policy owned by the deceased on their
  own life with no named beneficiary pays the estate and counts in it.
- The CPP death benefit belongs to the estate (Readings). Where no heir in the plan takes the estate, the estate keeps
  it and reports it on its graduated rate estate's first T3 (twelve months from death, resident in the deceased's
  province; `cppDeathBenefit`, `estateReturn`), its after-tax amount joining `afterTaxEstate` (and `toHeirs` at the last
  death). Where the estate also winds up private shares in that first taxation year, both go on one T3 via the shares at
  death calculator (docs/model/shares-at-death.md), and the tax is deducted once. Where an heir in the plan takes the
  estate, the estate pays the benefit on to them when received (in equal shares among the heirs, excluding a separated
  spouse whose gifts were revoked): the T3 deducts it (s. 104(6)(b)) and each heir includes it on T1 line 13000 (s.
  104(13)(a), counted in GIS); if payment falls past the plan's end, neither is booked.
- A will's gifts to charities (`charitableGiftsByWill`, in `startDate` dollars grown with inflation to the death) are
  the estate's (s. 118.1(4.1)(a), (5)), made when it pays them, on the day it applies for probate: within 60 months of
  the death and of property it took on it, so s. 118.1(5.1) applies and the deceased's final return and the year before
  may claim them ((c)(i)(C)). At a first death with a survivor they are paid from the cash-flow account with the probate
  (by default January 1 of the next year: the year's `charitableGiftsByWill` flow); at the last death, and for an estate
  leaving the household, they come off `afterTaxEstate` (and `toHeirs`). The plan assumes the estate holds enough of the
  deceased's own property to pay them, so that every gift's subject is property it acquired on and as a consequence of
  the death, or property substituted for it (s. 118.1(5.1)(b)): it doesn't check it. What passes outside the estate
  (joint property to the survivor by right of survivorship, a registered plan or policy to its named beneficiary) isn't
  the estate's to give, and at a first death the plan pays the gifts from the cash-flow account, which may hold the
  survivor's money too; a will giving more than the estate's own property would need its gifts cut to it, which the
  request can express by giving less. They are the deceased's returns' alone, never the couple's pool. The final return
  claims them after its other gifts (docs/model/personal-tax.md, Conventions, The estate's gifts last); what it leaves
  goes back to the year before through the carry-back (`PersonalTaxPolicy.giftsCarriedBack`, docs/model/projection.md,
  Gifts carried back at a death; at a death decided after the run, before the shares at death are worked: Conventions,
  Gifts before the shares), taken there after the year of death's own and pooled gifts; what both leave is on the
  estate's first T3 (`donations`, with `donationsClaimedByTheDeceased`, docs/model/estate-tax.md: the year before's as
  last assessed, and the final return's, its `estateGifts` less what its response carries forward), up to 75% of its
  income. What none claims is lost: the plan files no later T3 of the estate's (docs/model/README.md, Scope). Where the
  estate's first T3 is the shares at death calculator's (the wind-up's dividends on it), the gifts are on it (its
  `estates[]`' `donations` and `donationsClaimedInYearBefore`, the year before's as last assessed; what the final return
  deducts is each way's own, its claim of the `estateGifts` the plan brings to it, and the T3's claim the calculator's:
  the plan works out neither, docs/architecture.md, Principles), against the dividends' income, and no other T3 is filed
  for that year: a CPP death benefit the estate pays on to its heirs is then on neither (it adds nothing to the T3's
  income, deducted as it's paid on, s. 104(6)(b)). What the year before leaves of the gifts once a later rework lowers
  its claim goes to the T3 too, not back to the final return as an own gift does (`giftsLeftBack`): the final return
  claimed first, as far as its federal tax could use them, its claim held at that once decided (at a death decided after
  the run, chosen on what the year before then took), so it is taken to have no use for them; no individual's return
  deducted them, so they are the estate's to claim (s. 118.1(1) "total charitable gifts" (c)(ii)). No plan reaches this
  path: the year before's claim, held, is lowered only past its line 9 limit, all of its net income ((a)(ii)), and the
  reworks a plan makes only add to it (a loss found superficial, denied, s. 54; a capital dividend past the CDA paid
  taxable, s. 83(2)(a); amended EI slips, a credit), while losses carried back to it are deductions below net income and
  leave the limit where it was. It is kept for a rework that would lower it, and `HouseholdTaxTest` gives it one no plan
  makes.
- `Estate` embeds the probate calculator's `Probate` response directly (`Estate.probate`). What comes off a leaving
  estate's `afterTaxEstate` is the final return's balance owing, the probate, the estate's own T3 tax (on any kept CPP
  death benefit or FHSA distributed to the estate), the shares' tax, the gifts by will, what the deceased owes the
  plan's corporations (`owedToCorporations`), and any household debts repaid by the estate (unsecured debts not
  continuing with a surviving co-owner, and secured debts whose property passes to the leaving estate; a debt secured on
  a property also reduces its probate value as an encumbrance).
- Real estate is passed to the property at death calculator at year-end value and `adjustedCostBase` (defaulting to
  start value). A share passing to a surviving spouse rolls over at cost (s. 70(6)), unless `electOutOfSpousalRollover`
  elects s. 70(5) under s. 70(6.2) (exempting any designated principal-residence gain under s. 40(2)(b), denying any
  personal-use loss on a home or cottage under s. 40(2)(g)(iii) while stepping the deceased's share's cost to fair
  market value, and leaving a surviving co-owner's own share at cost); otherwise it is deemed sold on the final return
  (s. 70(5)) and held at fair market value thereafter. At a first death, the surviving household pays the tax and
  probate from cash (or records a shortfall) so the property passes whole; at the last death, the estate owes them off
  `afterTaxEstate`.

## Who inherits from a separated spouse

- Property held alone passing under a will (`PRIMARY_WILL` or `SECONDARY_WILL`, including accounts, real estate and
  private shares) goes to the spouse unless the deceased's province revokes will gifts to a separated spouse (Ontario
  SLRA s. 17(3)-(5), Readings). Where revoked, the spouse is treated as having predeceased: property passes to the
  estate with no s. 70(6) rollover, even though the separated married spouse remains a spouse under the Income Tax Act.
  Joint property still passes by survivorship and `OUTSIDE_ESTATE` accounts still pass by beneficiary designation (Part
  III, ss. 51, 52(1)); a registered plan or TFSA passing under the will is revoked and taxed on the final return (s.
  146(8.8)).
- **Estate leaving the household**: where someone in the household outlives the year but no one in it takes under the
  will (only a spouse whose gifts were revoked survives), will property leaves the household at death for heirs outside
  the plan: real estate, private-company shares (wound up the day after the death year and removed from household net
  worth from the next year, docs/model/shares-at-death.md), uninherited sole accounts, registered plan payouts to the
  estate, and salary owed at death (net of tax withheld). The estate pays the final-return tax (s. 159), probate, any
  post-year-end reassessment (`reassessedTax`), debts owed to plan corporations (`owedToCorporations`, unless the estate
  winds up that corporation itself), and household debts repaid by the estate, all deducted from the estate row's
  `afterTaxEstate` (which may go negative if debts exceed assets).
- Where a first death has no spouse (other than s. 17(3) revocation), surviving taxpayers in the household inherit real
  estate, sole accounts (taxed as sold), registered plan payouts and salary owed at death in equal shares.
- An earlier estate holding a deceased's private shares for heirs in the plan counts in yearly net worth
  (`netWorth.estates`) from its wind-up year: what the wind-up paid for the shares (and the price of those a corporation
  it held part of redeemed the same day, s. 84(3); docs/model/shares-at-death.md, In the projection) less death-year tax
  (final return and estate T3), held flat in nominal terms (deflated by inflation in real terms), adjusted for any life
  insurance policies taken in kind (claims paid less wind-up value and premiums). It is included in `combined` and
  `total` net worth (not `household` or `corporations`) and at plan end forms part of `familyShares` and `toHeirs`.
- Separation revocation reads the union's `endDate` (first day apart, for the three-year test), `affairsSettledDate`
  (latest separation agreement, court order or family arbitration award, for s. 17(5)), and
  `contraryIntentionAppearsByWill` (default false).

## Readings

- **Separated spouse under Ontario's Succession Law Reform Act** (R.S.O. 1990, c. S.26): on divorce (s. 17(2)) or
  separation (s. 17(3)), gifts to the spouse in a will and their appointment as executor or trustee are revoked (unless
  a contrary intention appears by the will) and the will is read as if the spouse predeceased. On an intestacy, s.
  43.1(1) revokes the spouse's share on the same test with no contrary-intention exception. The test (ss. 17(4),
  43.1(2)) requires that before death they (a) lived separate and apart due to marriage breakdown for three years
  immediately preceding death, or entered a valid separation agreement, court order or family arbitration award, and (b)
  were still living separate and apart at death. In force January 1, 2022 (ss. 17(5), 43.1(3)): applies only where the
  triggering event is on or after that date (and for the three-year period, only where they began living apart on or
  after it). The three-year period includes both the first day apart (`endDate`) and the day of death (Legislation Act,
  2006 s. 89(4)). The Act's "spouse" is married spouses only (Family Law Act s. 1). Joint tenancies (survivorship) and
  Part III beneficiary designations (ss. 51, 52(1)) are outside the will and unaffected. Because s. 70(6) requires the
  property to pass to the spouse as a consequence of death, revocation denies the rollover.
- **Who reports the CPP death benefit**: payable to the estate (CPP Act s. 71(1)) and included in the estate's income on
  its T3 (ITA s. 56(1)(a.1); excluded from the deceased's final return by s. 56(1)(a)(i)(F)). Amounts paid or payable to
  a beneficiary in the estate's taxation year are deducted by the estate (s. 104(6)(b)) and included by the beneficiary
  on T1 line 13000 (s. 104(13)(a), T3 box 26). The engine follows the Act and files the estate's T3 rather than using
  CRA's T4011 administrative concession. For GIS, OAS Act s. 2 "income" (c)(ii) deducts a CPP death benefit only to the
  extent included under s. 56(1)(a.1); a beneficiary includes it as trust property income under ss. 104(13) and
  108(5)(a), so GIS counts it.

## Conventions

- **GRE first taxation year**: twelve months from death to the day before its anniversary, the maximum allowed by ss.
  249(1)(b) and 249(5).
- **Principal residence designation**: `RealPropertySales` and `ResidenceDesignations` track each property's acquisition
  year from `Property.acquired` (defaulting to plan start), prior spent years from
  `opening.principalResidenceYearsDesignated`, and s. 40(4) spousal rollover history. When any property sets
  `principalResidence: true`, that property is designated for every open eligible Canadian-resident year from
  acquisition (or rolled-over history) to sale or death, and other residences receive none; otherwise
  `RealPropertyCalculator` splits family-unit designations automatically across eligible personal-use residences
  according to `RealPropertyPolicy`. (`PropertyAtDeathRequests.pageRequest` designates only `principalResidence: true`
  from `Property.acquired` to death.)
- **Heirs' estate figures**: `toHeirs` at plan end is what the household's last estate leaves (plus any earlier estate
  holding private shares for plan heirs). An earlier estate that left the household reports its own `afterTaxEstate` on
  its `estates` row and is excluded from `toHeirs` and `familyShares`; its wholly owned corporations are wound up the
  day after the death year and no longer projected.
- **Where a gift by will is claimed**: the final return first, as far as its federal tax can use it; then the year
  before, through the carry-back's chosen claim (the least that takes its federal tax); then the estate's first T3
  within its limit; then the final return, any separate return of rights or things, and the year before past the federal
  tax with what the T3 leaves lost (for an estate whose first T3 winds up shares, the final return's raise happens
  inside the shares at death calculator per way and the year before's in `CarryBackBook` once the chosen way's T3 has
  claimed). The law leaves the split to the legal representative and the trustees (s. 118.1(3), "such amount as the
  individual claims"; s. 118.1(1) "total charitable gifts": each gift deducted once). Why this order: the two T1s have
  the 100% limit and graduated rates on the deceased's income, where the estate's T3 has 75% of its own income, usually
  little, yet a T3 with income saves both federal and provincial tax while a final return past the federal tax saves
  provincial tax alone; and a claim on the T1s is settled with the final return's balance rather than waiting for the
  estate's year. The alternatives: the estate's T3 first (it often has no income to claim against, so the credit would
  be lost), or the year before first (it would leave the final return's tax unused while the year before is reassessed
  for less).
- **Gifts before the shares**: at a death decided after the run (the last, or one whose shares no one in the plan
  inherits: docs/model/projection.md, Carry-backs decided after the run), the year's gifts (the deceased's own, the
  household's they made, and the will's) go back to the year before after the run but before the shares at death are
  worked, on the final return with every gain the run doesn't have but the shares' (the real estate's in), by the order
  above; the year's losses go back after the shares, on the chosen way's gain, and the gifts not again. So the year
  before's claim is an input every way of the shares sees (`estates[].donationsClaimedInYearBefore`, and the final
  return's gifts less what went back), and each way's final return claims its own of what's left (s. 118.1(3), "such
  amount as the individual claims"), the T3 the rest: the deceased's claim on the final return isn't held at its first
  value, as a survivor's is. Why: the year before's claim is decided on a way's final return and each way's figures need
  that claim, a cycle; deciding it first, as the gifts were on the other income, breaks it, as the shares at death
  calculator charges the shares only what they add (the gifts first take the tax on the T3's other income,
  docs/model/shares-at-death.md), and the decision then reads the gains the shares deem on it. Where gifts run short,
  the year before takes what the final return without the shares' gain leaves, and a way's gain is met by what's left.
  No claim at this step rises past the federal tax (personal tax's `GiftsClaimed.UP_TO_THE_FEDERAL_TAX`): what the two
  returns' federal tax leaves isn't lost, as each way's filing of the final return claims it, at the federal rate too
  (s. 118.1(3), "such amount as the individual claims": the claim is the individual's to choose). That is the
  convention's cost: the year before takes gifts the final return with the shares' gain would have claimed at a higher
  rate (the highest individual percentage on what the gain puts past the top bracket's threshold, where the year
  before's income stays under it: s. 118.1(3), C and D(b)(ii)), so the household can pay more tax than if each way had
  claimed first; each way carrying back itself, the first alternative below, avoids it. And at such a death the gifts go
  back before a final-return loss does (elsewhere the loss goes first): the loss waits for the shares' gain it meets (s.
  111(8)). So that the gifts don't crowd it out, the year before's claim is sized with the year's losses carried back
  first, as the calculator chooses them on the final return without the shares' gain, but not booked then: the gifts
  take only what those losses leave, and the losses, decided after the shares on the chosen way's gain, find their room
  there. A way whose gain absorbs more of a loss leaves the year before room the gifts didn't take. The alternatives:
  each way carrying back itself (the year before in the shares request's `finalReturns.precedingYears`, the calculator
  choosing that way's claim there), exact for every way but the carry-back search in every way, and the year before's
  change counted in both the shares' `finalReturnTax` and the after-run changes; or the after-run decision iterated with
  the shares to a fixed point, which the book can't do, as a carry-back once decided is booked, not undone.
- **Estate heirs**: before the last death, an estate's heirs remain fixed as determined at the first death for every
  subsequent projected year (docs/model/association.md).
- **Post-mortem pipeline (`pipeline`)**: when `ProjectionRequest.pipeline` is supplied (`distributedOnWindingUp`
  explicitly specified and optional `outlaysAndExpenses`), every open corporation at the last death must be held wholly
  by that single deceased taxpayer (`PipelineHeldWholly`); `SharesAtLastDeath` attaches the pipeline to each last-death
  holding so `PIPELINE` competes alongside double tax, loss carry-back, and the 50% solution on the plan's closing day,
  and reads what the shares pay the estate from the calculator (`payoutToEstate`, `paidToEstate`: the outlays off).
