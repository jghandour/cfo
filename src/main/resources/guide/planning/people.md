---
title: "People and couples"
order: 4
---

### Birth date and life expectancy

The age to plan to: each person is taken to die at the end of their life-expectancy year. Planning past average life
expectancy (e.g. 92-95) is common, so money doesn't run out early. At most 150.

### Retirement date

The last day of work: salary stops the day before it, and a group RRSP unlocks on it. It's a decision, so it's set on
the Strategy page (*Retirement and pensions*) with when CPP and OAS start.

### Disability tax credit (DTC)

Tick for an approved disability tax credit (form T2201).

### Infirm

Tick (`infirm: true`) for someone who depends on their spouse throughout the plan because of a physical or mental
impairment, or set `infirmFrom` / `infirmTo` for an infirmity beginning or ending during the plan (any calendar year
overlapping `[infirmFrom, infirmTo]` counts under ITA s. 118(1)(a) C and (d), "at any time in the year"): the spouse
claiming the spouse amount for them adds {ref tax/personal/{year}/federal.json:credits.spouse.infirmAddition as=dollars}
to it federally, and where the Canada caregiver amount for them
({ref tax/personal/{year}/federal.json:credits.caregiver.infirmAdult.amount as=dollars}, less their income over
{ref tax/personal/{year}/federal.json:credits.caregiver.infirmAdult.reducedWhenIncomeExceeds as=dollars}) is more, the
difference too (line 30425). Ontario gives nothing more for a spouse's infirmity.

### U.S. social security since before 1996

Tick for someone with a U.S. social security income (see [Income](../planning/income.md)) who has lived in Canada, and
received U.S. social security benefits each year, since before 1996, or whose spouse did and died, the benefits received
by one of them each year since before 1996 and the survivor living in Canada since the death (ITA s. 110(1)(h)): line
25600 deducts {ref tax/personal/{year}/federal.json:usSocialSecurityDeductionRate as=percent} of the benefits more,
beside the treaty's exempt share.

### Supports their spouse

Tick for each spouse who supports the other: only a spouse named as supporting (`supporterIds`) may claim the spouse
amount (line 30300 and the province's), as the law gives it to the one who supports (ITA s. 118(1)(a)). Both may be
ticked; unticked for both (`supporterIds: []`), neither supports the other and neither claims it. A couple plan must
give `supporterIds`.

### Provincial credits in one payment

Tick if you ask, in each return, to have the province's credits for the next July to June paid at once at the end, in
June, where the province allows it (Ontario's combined provincial benefit over
{ref benefits/credit/{year}/on.json:smallAnnualAmount as=dollars}). A year at or under that is paid at once in its first
month anyway; one who dies or leaves the province during the year is paid monthly instead.

### Home in Northern Ontario, leaves Northern Ontario on

Tick if their home is in Northern Ontario (the districts of Algoma, Cochrane, Kenora, Manitoulin, Nipissing, Parry
Sound, Rainy River, Sudbury, Thunder Bay and Timiskaming): with the rent or property tax the budget marks for the home,
it adds the Northern Ontario energy credit to the provincial benefit under provincial tax law, for each month they live
there. *Leaves Northern Ontario on* is the day they move to a home elsewhere in the province; the credit ends from the
next month. Asked only in Ontario.

### Family allowance (a child's)

Which parent CPP counts as the child's family allowance recipient until they're 7: the one paid the Canada child
benefit, or the other where they stayed home as the child's primary caregiver (CPP Regulations s. 77(1)). Their months
with the child can raise their CPP (*Family allowance months and disabilities*, under CPP). Empty: the one paid the
benefit. After the child's death, the six months the benefit still counts it for are the one paid it, whoever this
names.

### Eligible dependant claimed by (a child's)

The parent the two agree claims the amount for an eligible dependant for the child (line 30400) for a year in which both
could: each without a spouse at some time in it and the child living with them then, as separated parents sharing its
custody may be. Only one person may claim it for a child, and where those who could don't agree, no one may (ITA s.
118(4)(b)). The sales tax credits read it (the return doesn't yet): the claimant has the spouse's amount for the child
in the benefit year that year's income sets. *Not agreed*: where two could, neither claims it; where only one could,
that one does.

### Shared custody (a child's)

The runs of months the child's two parents, living apart, each have it at least
{source "ITA s. 122.6 \"shared-custody parent\" (b)": 40%} of the time or about equally (a shared-custody parent, ITA s.
122.6): each parent in the plan is then paid half the child benefits (s. 122.61(1.1); Ontario's s. 104(5.1)), on their
own family's income. Not while the two are together in the plan. A custody that stops and starts again is a run each
time; an empty *to*: no end. Shared custody ends with a parent's death: the survivor has the child from the next month.

### Relationship, since, living together since, now (together, separated, divorced)

*Married* or *Common-law* adds a second person; *Now* says whether you're still together, and asks for the dates of a
separation or a divorce. A couple is married or common-law (CRA treats both the same; common-law from 12 months living
together, or sooner with a child). You're spouses from the year it starts (CRA takes your marital status on December 31;
leave *Since* empty when it's before the plan) until one of you dies or you separate (living apart 90 days because of a
breakdown). *Living together since* is when you began to live together, if before *Since* (before a marriage, say): CPP
sharing counts the months you lived together; empty, from *Since*, and with neither, every month you could both
contribute. *Each expected to survive a year at the marriage* (on by default): when one of you dies within a year after
the marriage, CPP pays the other a survivor's pension only if Service Canada is satisfied the one who died was then
healthy enough to expect to live a year, or you had lived together a year or more counting the time before the marriage
(CPP Act s. 63(7), (7.1)); turn it off where it wasn't so. From the year of a separation there is no pension income
splitting and GIS uses each income alone; CPP sharing ends the twelfth month after it. Spousal RRSP withdrawals made
from the separation's date on aren't attributed to the contributor (those before it still are), and the spouse amount is
still claimed that year on the other's income while you lived together (to the separation's date), not after it. At a
death a separated married spouse still receives the rollovers (registered plans, a TFSA, non-registered accounts and
private-company shares at their cost) until a divorce; a separated common-law partner doesn't. Not covered: dividing
property on a separation. *Elected out of attribution while apart*: living apart, you can jointly elect, filed with a
return, not to have a gain or loss on property one of you gave the other attributed to the giver (ITA s. 74.5(3)(b));
without it a married spouse's gains are still attributed until a divorce. What one of you held alone passes by the will
to the other, but the province's succession law can revoke a will's gifts to a separated spouse: Ontario's provincial
succession statute does when, before the death, you had lived apart for three years having begun on or after January 1,
2022, or signed a separation agreement or had a court order or family separation's date; the agreement, order or award
is the plan's `affairsSettledDate` on the relationship (the latest made so far: one on or after that day is enough,
whatever came before it). Then what was held alone is taxed as sold at the death and doesn't roll over; accounts passing
outside the estate (a registered plan or TFSA naming the spouse, its default) and property held jointly still pass to
them; an RRSP, RRIF or TFSA set to pass under the will doesn't. Where no one else in the plan survives, what the will
gave leaves the household at the death for the estate's other heirs: the estate pays the final return's tax and the
probate from it, and the estate's row shows what those heirs receive after them (not counted in the end's amount to
heirs). A will that says its gifts to the spouse stand anyway shows a *contrary intention*: the plan's
`contraryIntentionAppearsByWill` on the person who made it (your lawyer can say whether yours does); a will made after
you separated that still leaves things to your spouse is one. The plan takes each of you as having a will that leaves
what you hold alone to the other; without a will, the province's intestacy rules give a separated spouse nothing on the
same test. It applies the succession law of the province you live in at the death to real estate everywhere, though land
elsewhere follows the law where it is.

A will names its estate trustees and whom its residue goes to where the gift to the spouse doesn't take effect (its
*gift over*). Neither changes who takes what in the plan, but both decide whether an estate holding a corporation's
shares is associated with other corporations, and so shares their small business limit (ITA s. 256): the estate's shares
are its trustees' (s. 104(1)) and are deemed its gift-over beneficiaries' by their shares (s. 256(1.2)(f)). The plan
file takes a person's `estateTrusteeIds` and `giftOverBeneficiaries` (each an `id` and its `interestValue`, its share of
the residue, left out an equal share of what the given ones leave). Each is one of the plan's people or listed in the
plan's `outsidePeople`, with whom they're related to by blood, marriage or adoption (`relatedPersonIds`: the plan's
people or other outside people, named on either side). A trustee who has died controls nothing from the death (the plan
names no successor). Two estates under the same trustees aren't associated for that alone where they arose on the deaths
of people at arm's length with each other (s. 256(4)); spouses never are. Left out, none named, as the plan had them
before.

### At a death

The final return is filed for the year of death. RRSPs, RRIFs and locked-in accounts roll over tax-free to a surviving
spouse (give the spouse an RRSP to receive them); a spouse with none is taxed on the balance as their own income, and
with no spouse the whole balance is income on the final return. Other property is deemed sold, its gain taxed, unless it
passes to a spouse. A salary owed at death is a *right or thing* (ITA s. 70(2)): on the final return, or on a separate
return with the personal credits again, whichever leaves less tax. The survivor gets the CPP survivor's pension and
death benefit (see [CPP](../personal/cpp.md)). The estate then pays probate on what passes under the primary will (see
[Probate](../estate/probate.md)), with its application for probate: the plan file takes a person's
`probateAppliedDaysAfterDeath` (up to a year; left out, 1 — the day after the death) and
`probateGrantedDaysAfterApplication` (left out, the same day), from the lawyer's or the court's usual times; the page
keeps them. At 1 or more, a first death's probate falls in the next year (0 pays it on the death's day). A will's gifts
to charities (`charitableGiftsByWill`) are paid that day too, out of what passes to the survivor (at the last death, out
of the estate); the tax credit for them goes first on the final return, then on the year before's return (refiled), then
on the estate's first return, whichever can still use it. The estate's row shows when it's paid and when the province's
return of the estate is due (Ontario's: 180 days after probate is granted). At the last death the estate winds the
corporations up the day after, or the plan file's `corporationsWoundUpDaysAfterLastDeath` later (up to 1,095 days, 1,094
after a death in a leap year, to the December 30 three years on: within the estate's first three taxation years, where
its loss on the shares carries back to the final return, ITA s. 164(6), each at most twelve months, s. 249(5); the page
keeps it). Later than the day after, the corporations run on to that day (their income, growth and tax, nothing paid to
the family), and the wind-up is worked from what they hold then; the shares' value at the death stays the plan's last
year end's.

## Fields

- `Taxpayer.birthDate`: their birth date; their age, and what turns on it (pensions, conversions, credits), is read from
  it.
- `Taxpayer.retirementDate`: the day they retire: their salaries end the day before it unless set otherwise, and
  retirement-based starts count from it.
- `Taxpayer.lifeExpectancy`: the age they are taken to die at; alive through the calendar year they reach it.
- `Taxpayer.instalments`: how they pay tax not withheld (a method; left out, AUTO, where CRA's reminders ask and the
  year's own tax is over the threshold too).
- `Taxpayer.infirm`: they are infirm for every year of the plan: a spouse claiming the spouse amount for them adds the
  infirmity and caregiver amounts past it. Leave unset when giving `infirmFrom` or `infirmTo`.
- `Taxpayer.infirmFrom`: the first day they depend on their spouse because of mental or physical infirmity (any calendar
  year overlapping `[infirmFrom, infirmTo]` counts under ITA s. 118(1)(a) C and (d)(ii)(A)).
- `Taxpayer.infirmTo`: the last day they depend on their spouse because of mental or physical infirmity; left out, no
  end.
- `ProjectionRequest.supporterIds`: who of a couple supports their spouse for the spouse amount (ITA s. 118(1)(a));
  required for a couple (empty list where neither supports, one or both where they do).
- `Taxpayer.childCareElectedHigherIncome`: where the couple's incomes are equal; neither elected, neither deducts the
  expenses that year.
- `Taxpayer.usSocialSecurityBenefitsSinceBefore1996`: they meet s. 110(1)(h)(i) or (ii) (resident in Canada and
  receiving U.S. social security benefits each year since before 1996, or the surviving spouse of one who was): line
  25600 deducts more of their U.S. social security benefits; left out, they don't.
- `Taxpayer.contraryIntentionAppearsByWill`: their will shows a contrary intention, so its gifts to their spouse stand
  though the province's succession law would revoke them on a separation; left out, it shows none.
- `Taxpayer.estateTrusteeIds`: the estate trustees their will names (the plan's people, or its `outsidePeople`), whose
  the estate's shares are for association (ITA s. 104(1)) while they live. Where the taxpayer is the last trustee of a
  trust of the plan's, or of an estate, to die, the province's trustee law has their estate trustees act for it from the
  death until new trustees are appointed (under provincial trustee law), its shares theirs for association too; left
  out, none: the plan assumes no estate trustee a will doesn't name (a convention), so such a trust has no one acting
  from the death (unless it gives new trustees, `Trust.newTrusteeIds`).
- `Taxpayer.newEstateTrusteeIds`: the estate trustees appointed in place of the last of their `estateTrusteeIds` to die
  (the plan's people or its `outsidePeople`, neither the taxpayer nor one of those it replaces), acting for the estate
  from that death (the plan takes no day of its own, a convention), in place of that trustee's own estate trustees; left
  out, none appointed.
- `Taxpayer.giftOverBeneficiaries`: whom their will's residue goes to where the gift to the spouse doesn't take effect,
  each deemed to own their share of the estate's shares (ITA s. 256(1.2)(f)(iii)); left out, none.
- `Taxpayer.GiftOverBeneficiary.id`: the plan's person, or one of its `outsidePeople`.
- `Taxpayer.GiftOverBeneficiary.interestValue`: their share of the residue (more than 0, at most 1, together at most 1);
  left out, an equal share of what the given ones leave.
- `ProjectionRequest.outsidePeople`: the people outside the plan its wills name as trustees or gift-over beneficiaries.
- `OutsidePerson.id`: their id, used in the wills; not one of the plan's people.
- `OutsidePerson.relatedPersonIds`: whom they're related to by blood, marriage, common-law partnership or adoption (ITA
  s. 251(2)(a)): the plan's people or other outside people, never themselves, a pair named on either side; left out,
  none but those naming them.
- `Taxpayer.charitableGiftsByWill`: what their will gives registered charities, in the plan's start-date dollars (grown
  with inflation to the death). The estate pays it the day it applies for probate; it's claimed on the final return
  first, then the year before, then the estate's own return. Left out, none.
- `Taxpayer.probateAppliedDaysAfterDeath`: the days after their death their estate representative applies for probate,
  the province's tax paid with it (a planner's convention; 0 to 365; left out, 1 — the day after the death).
- `Taxpayer.probateGrantedDaysAfterApplication`: the days after the application probate is granted, the province's
  return of the estate due from it (0 to 730).
- `Taxpayer.provincialCreditSinglePayment`: take the province's sales tax credit as a single payment where its act
  allows it.
- `Taxpayer.independentlyManagedCorporationIds`: the plan's corporations whose business and affairs they manage, while
  under 18, without a significant degree of a parent's influence (ITA s. 256(1.3)): their shares aren't counted as a
  parent's.
- `Taxpayer.HoursWorked.year`: the year the hours are for, before the plan as well as in it.
- `Taxpayer.HoursWorked.averageWeeklyHours`: the average a week in a plan corporation's business in the part of that
  year it operated; 20 or more is actively engaged.
- `Taxpayer.Opening.tfsaRoom`: on the start date, shared across their TFSAs; negative, already over-contributed.
- `Taxpayer.Opening.rrspRoom`: from the latest notice of assessment, shared across their RRSPs, group RRSPs and the
  spousal RRSPs they contribute to.
- `Taxpayer.Opening.aipRrspReductionsUsed`: the accumulated income payments their RRSP deductions reduced in earlier
  years (T1172 line 5 of each year's); with this year's, at most the lifetime limit.
- `Taxpayer.Opening.undeductedRrspPremiums`: the over-contribution tax starts from it; empty, the unused contributions,
  as if nothing had been received out of the plans as income.
- `Taxpayer.Opening.taxOwing`: last year's tax still owing at the start (T1 line 48500; negative, a refund due, line
  48400), settled on the first balance-due day or on the start when that is later.
- `Taxpayer.Opening.netTaxOwing`: last year's net tax owing (s. 156.1(1): line 42000, line 42200 and line 42800, less
  the tax deducted at source, line 43700, and lines 45300, 45200 and 47900), which with the year before's decides
  whether this year's instalments are due and what CRA's reminders ask. Never below nil: where the credits pass the tax
  it is nil (ITA s. 257), though the provincial instalment base may be negative.
- `Taxpayer.Opening.netTaxOwingYearBefore`: the year before last's net tax owing, from which CRA's reminders ask a
  quarter in March and June; none given, none. Never below nil, as last year's.
- `Taxpayer.Opening.instalmentBases`: last year's instalment bases, one for each tax, from last year's return: paying
  every quarter takes a quarter of each; none given, none.
- `Taxpayer.Opening.donations`: of earlier years not yet claimed, by the year made; claimed with the year's own, oldest
  first, until five years after.
- `Taxpayer.Opening.provincialTuitionCarriedForward`: the province's unused tuition and education credits, as its notice
  of assessment shows them, as an amount (the province's form's line for it: Ontario's Schedule 11, line 1); claimed as
  far as each year's provincial tax takes it (for Ontario, the notice of assessment already reflects the provincial
  December 31, 2017 residency condition).
- `Taxpayer.Opening.pre1986CapitalLossBalance`: the start year's pre-1986 capital loss balance, as their records give
  it; no more than the net capital losses of years before 1986.
- `Taxpayer.Opening.splitPensionDeduction`: last year's line 21000, the pension split with their spouse; the first
  year's split near the least tax keeps nearest it, where last year's spouse is still this year's.
- `Taxpayer.Opening.yearBefore`: assessed net and adjusted income for the taxation year before the plan's start year
  (base year for July–December benefits and OAS recovery withholding in the start year, and January–June of the next).
- `Taxpayer.Opening.twoYearsBefore`: assessed net and adjusted income for two taxation years before the plan's start
  year (base year for January–June benefits and OAS recovery withholding in the start year).
- `Taxpayer.BaseYearIncome.netIncome`: T1 line 23600 net income for the pre-plan base taxation year.
- `Taxpayer.BaseYearIncome.adjustedIncome`: adjusted income for the pre-plan base taxation year (net income plus split
  income); empty, taken as net income.
- `UnionRelationship.type`: whether they are married or common-law partners.
- `UnionRelationship.startDate`: the day they became spouses (CRA: 12 months together, or a child, for common-law);
  empty, before the plan.
- `UnionRelationship.cohabitationStartDate`: the day they began living together, if before the start date; CPP pension
  sharing counts the months they cohabited; empty, the start date.
- `UnionRelationship.endDate`: the day they separated (living apart 90 days because of a breakdown); no longer spouses
  from that year; empty, none.
- `UnionRelationship.divorceDate`: the day of the divorce, on or after the separation: the spouse is no longer one for
  the rollovers; empty, none.
- `UnionRelationship.affairsSettledDate`: the latest separation agreement, court order or family arbitration award
  settling their affairs after the breakdown, with which the province's succession law may revoke each will's gifts to
  the other; empty, none.
- `OasPension.residencyYears`: the whole years lived in Canada after 18, as of 65 (47 at most); empty, the full
  pension's years.
- `OasPension.residencyMonths`: the months lived in Canada beyond those whole years, as of 65.
- `OasPension.residencyMonthsBefore1952`: the months of that residence before January 1, 1952, which the United States
  agreement counts only from then; only one 18 before 1952 has any.
- `OasPension.statusOnJuly1977`: what they were on July 1, 1977; empty, none of the statuses.
- `OasPension.residentInCanadaSince`: the day the residence counted at 65 last began; empty, the months just before the
  65th birthday.
- `OasPension.presenceBeforeResidenceMonths`: the months present in Canada after 18 before that residence began.
- `OntarioHome.northern`: their principal residence is in Northern Ontario, for the Northern Ontario energy credit.
- `OntarioHome.leftNorth`: the day they moved out of Northern Ontario; left out, they don't move.
- `EarningsCppPension.earnings`: their pensionable earnings by year before the projection start (later years are the
  plan's salary).
- `EarningsCppPension.postRetirementBenefitsInPay`: the number of post-retirement benefit entitlements already in pay.
- `EarningsCppPension.stopsContributing`: they stop contributing to CPP once the pension starts, rather than assuming
  contributions continue.
- `EarningsCppPension.Disability.becameDisabled`: the month they became disabled, where the application came too late
  for the period's first month to be it (CPP Act s. 51.3); empty, the first month.
- `EarningsCppPension.Disability.applied`: the month they applied, as S.C. 2007, c. 11, s. 36 reads it; empty, the first
  month.
- `EarningsCppPension.Disability.from`: the first month of a period they were disabled.
- `EarningsCppPension.Disability.to`: the last month of that period; empty, it continues.
- `EarningsCppPension.FamilyAllowanceMonths.childBorn`: the month the child was born, for a child not in the plan (CPP
  Act s. 44(2.2)(b)(i)); empty, not known.
- `EarningsCppPension.FamilyAllowanceMonths.from`: the first month they were the family allowance recipient for the
  child.
- `EarningsCppPension.FamilyAllowanceMonths.to`: the last month they were the family allowance recipient for the child.
- `EarningsCppPension.FullDisabilityPensionRequest.prejudicedBySurvivorsPension`: they are financially prejudiced by a
  survivor's pension (CPP Regulations s. 54.4).
- `EarningsCppPension.FullDisabilityPensionRequest.prejudicedByDisabilityPension`: and also by the disability pension
  under s. 58(7), so the Minister can't act.
- `EarningsCppPension.FullDisabilityPensionRequest.toApplicantsAdvantage`: in the Minister's opinion paying the
  disability pension in full would be to the applicant's advantage.
- `EstimateCppPension.annualAt65`: the yearly pension at 65 from the Service Canada estimate, in start-date dollars.
- `EstimateCppPension.postRetirementBenefitsInPay`: the number of post-retirement benefit entitlements already in pay.
- `EstimateCppPension.stopsContributing`: they stop contributing to CPP once the pension starts; the estimate otherwise
  assumes contributions continue.
- `Residence.from`: the day their residence starts, in the province given; the first also applies before its date.
- `Residence.province`: the province they live in from that date; a year's province is the one they live in on December
  31.
