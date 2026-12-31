---
title: "Personal tax"
order: 1
operations:
  - personal-tax
  - personal-tax-marginal-rates
  - personal-tax-years
---

The **Personal Tax** page under **Calculators** works out one person's federal and Ontario tax for a year from income by
type (with *Load* buttons in the header to copy a household member's province and birth date from the open plan). A
couple's return, dependants, pension splitting and preceding years are worked out through the API
(`/api/v1/personal/tax`), the `personal-tax` tool and the plan. Give each person's age or birth date.

Each person's result has the year's instalments and *next year's instalment reminder*, as CRA works it from the year's
return: the year's net tax owing (total payable less the tax deducted), whether a reminder is sent (this year's or last
year's net tax owing over {ref tax/personal/payments.json:instalments.threshold as=dollars}), and for each of next
year's instalment days before a death what it asks (`reminders`) and a quarter of this year's instalment base
(`priorYear`). No instalment is due on or after the day a person dies.

Not covered: a year before the first this has the tables for (the error names it), what the T1 asks that the request has
no field for, and the form limits for deductions entered as their line totals; the lifetime capital gains exemption (s.
110.6) is not yet supported (no deduction is taken).

### Entering income

Amounts as received: dividends as paid, which the calculator grosses up (the page sends them as one T5 slip; the
calculator takes a T5 or T3 slip from each payer and gives each back with its taxable amounts and credit, T5 boxes 25,
26, 11 and 12, T3 boxes 50, 51, 32 and 39), capital gains as the net gain realized, each kind on its Schedule 3 line
(shares and units, bonds, real estate, personal-use property, and what T5 and T3 slips report), their total line 19700
(half taxable; a net loss as a negative gain, half carried forward). Capital gains on gifts of publicly listed
securities to qualified donees (Form T1170) are entered separately as `giftedSecuritiesCapitalGains`: they carry a
{source "ITA s. 38(a.1)": 0%} inclusion rate for regular tax and add nothing to line 12700 or Schedule 9's
{ref tax/personal/{year}/federal.json:credits.donations.netIncomeLimitShare as=percent} net income limit (enter the
gift's eligible amount in donations as usual; a capital loss on gifted securities stays in `sharesGainOrLoss`). *Capital
losses carried forward* are entered by the year of each loss, as the notice of assessment gives them; they come off
taxable income, the oldest first, up to the year's taxable gains, not off net income, so the recovery tax and
income-tested credits still see the gain. What's left of each year's is shown by its year. Dividends caught by
[TOSI](../planning/tosi.md) go in the split income boxes: taxed at the top rates less the dividend tax credit, left out
of net income. CPP and EI are worked out on employment income (*EI-exempt* for an owner-manager, who owns more than
{source "Employment Insurance Act s. 5(2)(b)": 40%} of the voting shares); CPP leaves out the months a CPP disability
pension was payable for and the pay after an election to stop contributing (Form CPT30) until it's revoked. *Carrying
charges* (line 22100: interest on money borrowed to invest, investment counsel fees), *Disability supports deduction*
(line 21500, Form T929), and *Moving expenses* (line 21900, Form T1-M) come off net income. *RRIF and LIF income* (T4RIF
box 16) goes on line 11500 from {source "ITA s. 118(7)": 65}, when it is pension income for the pension amount and
pension splitting, and on line 13000 before; one received because of a spouse's death is *Pension plan income* (T4A box
16), on line 11500 at any age. *U.S. social security benefits* (Form SSA-1099, Medicare premiums taken from them
included) go on line 11500 too, but are taxed as a CPP benefit would be: neither pension income for the pension amount
nor for pension splitting; {ref tax/personal/{year}/federal.json:usSocialSecurityExemptRate as=percent} of them, exempt
under the Canada–United States tax treaty, is deducted on line 25600, and
{ref tax/personal/{year}/federal.json:usSocialSecurityDeductionRate as=percent} more where you've lived in Canada and
received them every year since before 1996 (or are the surviving spouse of someone who did, as ITA s. 110(1)(h) has it).
Foreign tax paid is credited up to
{ref tax/personal/{year}/federal.json:foreignTaxCredit.propertyIncomeLimitRate as=percent} of the foreign income (the
rest deducted), and what the credits can't use is deducted too.

### Self-employment

A business you carry on alone is entered as its Form T2125, one for each business, its fiscal period the calendar year:
its income and expenses by the form's lines, the business part only. The calculator works Parts 3 to 5 and 7: food,
beverages and entertainment at their deductible share of what was paid
({ref tax/personal/{year}/federal.json:mealsAndEntertainmentDeductibleShare as=percent}, a long-haul truck driver's
{ref tax/personal/{year}/federal.json:longHaulTruckDriverMealsDeductibleShare as=percent}), and a work space in the home
limited to the business's income before it, the rest carried to next year's line 7L. Each business's net income goes on
line 13500, 13700 or 13900; a loss is a non-capital loss of the year, carried as other losses are. Line 27, their total,
is your self-employed earnings for the CPP: Schedule 8 Part 4 (or Part 5 beside a salary) works the contributions on
both halves, half the base contributions credited (line 31000, and Ontario's line 58280), the rest deducted (line
22200), all of them payable on line 42100. Where you pay tax by instalments, the contributions are added to each
instalment unless they're {source "Canada Pension Plan s. 33(1)": $40} or less; otherwise they're paid with the balance.
A return reporting business income is due later than others (June 15, ITA s. 150(1)(d)(ii)), but the balance is due on
the usual day: the calculator writes no filing day. A business with employment income, salary owed at death included,
has its CPP worked out from the salary (leave payDeductions out).

### A couple

The calculator picks the pension split (65+ pension income; or *Pension splitting* moves a fixed share of the most one
spouse may, or none; in a year married for only some months, the most is that part of a year's; through the API, given
year's split on the pensioner's `splitPensionDeductionLastYear`, T1 line 21000, the split nearest it of those within
five cents of the lowest tax), who claims the spouse amount and the donations, whichever gives the lowest household tax,
and each spouse claims the other's unused age, pension and disability amounts (Schedule 2). Only a spouse marked
*Supports spouse* (`supportsSpouse`) may claim the spouse amount (line 30300, ITA s. 118(1)(a)). Each medical expense
entry is claimed by its payer (`payerId`, ITA s. 118.2(1); attendant care and nursing home kinds carry the s.
118.2(2)(b.1) cap or bar the disability amount under s. 118.3(1)(c)/(2)(b)). Child care payments (`childCarePayments`,
Form T778 Part A) and medical care or supervision expenses for an under-18 disabled child reduce the under-18 disability
supplement past the year's threshold (ITA s. 118.3(1) C(a) and provincial equivalents). A couple's dependants go on the
return with the higher net income for Ontario's tax reduction. *Two people, not a couple* (under Household) is for two
who aren't married or common-law: each claims only their own credits, but in the year they separated one may claim the
spouse amount on the other's *Net income before separation*, their net income for the year while married and not yet
separated, with any split income added back (line 30300, ITA s. 118(1)(a), (4)(a.2)); left empty, the other claims none
for them. The spouse amount and the basic personal amount's phase-out read income with split income in it, as the age
amount does.

### Date of death

For someone who died in the year (their final return; the date must be in it): no alternative minimum tax, donations up
to all of net income, and capital losses off any income (s. 111(2)): the year's net loss on line 12700, those carried
forward on line 25300; what's left is shown. *Dies next year*, for the year before: donations up to all of net income
too. A plan's year of death also shows a rights or things return when the election leaves less tax. Its gifts are the
legal representative's to split with the final return (each return's Schedule 9 line 34000, ITA s. 118.93: together no
more credit than one return's), each return's limit the deceased's net income on the final return (the rights or things
aren't the deceased's income), not the rights or things return's own: left out, the final return claims what its tax can
use and the rights or things return what's left, as far as its tax can use it. So are the other credits ITA s. 118.93
lists (medical expenses, disability, the Canada employment, pension, CPP and EI, adoption and home buyers' amounts):
left out on both, the split leaving the least tax of those weighed, never more than leaving every line of the final
return's claims out would. Either return's claims given, ITA s. 118.93 holds one total of the credits the two returns
claim, the gifts' among them: the claims given stand as given (refused only where they alone pass the total, or a line
passes what the deceased was entitled to); the final return's lines left out are then claimed in full, in that order,
within what the total leaves after every claim given on both returns and its tuition (its gifts left out counted at the
most it can claim); and the rights or things return's lines left out take the rest (its gifts left out first, the
calculator's own election within what the final return and the total leave: what its tax can use, shown among the
elections; then line by line in that order), each within what the deceased was entitled to. So gifts given below what
one return could claim free room for the other lines, the final return's left out first. The total counts the tuition
(lines 32300 and 32400) as the final return's claims do; the rights or things return's tuition left out is nil, the
tuition staying as the final return claims it.

### Credits

Donations: {ref tax/personal/{year}/federal.json:creditRate as=percent} federally on the first
{ref tax/personal/{year}/federal.json:credits.donations.firstTier as=dollars}, then
{ref tax/personal/{year}/federal.json:credits.donations.aboveFirstTierRate as=percent}
({ref tax/personal/{year}/federal.json:credits.donations.highIncomeRate as=percent} on the part matching income in the
top bracket); Ontario {ref tax/personal/{year}/on.json:creditRate as=percent} then
{ref tax/personal/{year}/on.json:credits.donations.aboveFirstTierRate as=percent}; up to
{ref tax/personal/{year}/federal.json:credits.donations.netIncomeLimitShare as=percent} of net income, the rest carried
forward five years. The caregiver amount is for infirm dependants other than your spouse: list each adult's net income
(with any split income added back), and count infirm children under 18; each is claimed on the return of the person you
enter them for, and each raises the Ontario tax reduction (an infirm child counts as a child too). A spouse who can't
use the child's amount transfers it. A dependant's disability amount transfers less what their own tax, on the net
income entered for them, uses of it. One person alone, or one whose spouse died in the year (months married under 12,
the spouse's final return), claims the amount for an eligible dependant for one dependant 18 or under, infirm, or a
parent or grandparent, whichever saves most: their basic personal amount less the dependant's net income (line 30400;
Ontario's line 58160), and for an infirm adult, in place of the caregiver amount, only what that would add beyond it
(line 30425). *Eligible dependant amount* says who of you may claim it for the children and disabled dependants listed:
the one who, at some time in the year without a spouse, supports them in the home they keep and both live in (ITA s.
118(1)(b)); *No one* where neither does; left at *Whoever may*, either of you the rest of the rules allow. Two who both
could must agree on one (s. 118(4)(b)): name that one here. *Two people, not a couple* can't both claim an infirm adult:
that isn't calculated; enter the adult for the one who claims them. *Parents and grandparents* lists the net income of
each parent or grandparent (yours or your spouse's) you support in your home: unlike a child or another relative, one
may be the eligible dependant at any age, infirm or not (ITA s. 118(1)(b)(ii)(D)). *Grandchildren*, *Brothers and
sisters* and *Nieces and nephews* list the ages of the relatives under 18 (yours or your spouse's) you support in your
home who aren't your children (a child you have custody of and wholly support is a child: enter them with the children).
A grandchild, brother or sister may be the eligible dependant, as a child may; a niece or nephew isn't related in the
Act's sense (ITA s. 251(6)), so never is. Each counts in Ontario's tax reduction as a child does. *Adopted children*
lists for each child adopted under 18 whose adoption period ended in the year the eligible adoption expenses paid (an
agency's fees, court and legal costs, travel, translation, immigration) less what was reimbursed: each up to
{ref tax/personal/{year}/federal.json:credits.adoptionExpensesMax as=dollars} federally (line 31300) and
{ref tax/personal/{year}/on.json:credits.adoptionExpensesMax as=dollars} in Ontario (line 58330), on the return of the
person you enter them for (ITA s. 118.01). Two adopting the same child may share its credit; here one claims it all.
*Home buyers' amount* is for a home bought in the year and registered in your or your spouse's name, to live in within a
year, where neither of you lived in a home either owned in the four years before (or one bought for a relative entitled
to the disability amount, to suit their needs): up to
{ref tax/personal/{year}/federal.json:credits.homeBuyersAmount as=dollars} federally (line 31270, ITA s. 118.05); two
entitled for the same home share it. Ontario has no such credit. *Tuition fees* and *Unused tuition amount* are the
year's eligible tuition fees (the T2202 slips) and the unused federal tuition amount your notice of assessment carries
forward: the unused amount is claimed first, then the fees, each only as far as your federal tax after your other
credits takes it (line 32300, ITA s. 118.5, s. 118.61); what's left carries forward, with no end. *Unused provincial
tuition amount* is the unused tuition and education amount your notice of assessment carries forward for your province,
where its Act still lets one be claimed: claimed as far as your provincial tax after its other credits takes it, the
rest carried forward. In Ontario it is what is left of the credits earned before 2018 (the provincial tax form's line
58560 under provincial tax law), nil for someone not resident in Ontario at the end of 2017. *Tuition designated* is
what a student designates (on the T2202's back, or Schedule 11) for their spouse, or, when not in a couple, for a parent
or grandparent: the year's fees their own tax doesn't take, up to
{ref tax/personal/{year}/federal.json:credits.tuitionTransferMax as=dollars} and the amount designated, go to the
spouse's Schedule 2 (line 32600) and come off what the student carries forward (ITA s. 118.81, s. 118.8). *Tuition from
children* is, for each child or grandchild who designated you, the amount on their Schedule 11, up to
{ref tax/personal/{year}/federal.json:credits.tuitionTransferMax as=dollars} each (line 32400, s. 118.9). Ontario has no
tuition credit to transfer. The people a dependant is entered for are taken to keep the home the dependant lives in.
*Infirm* is for someone who depends on their spouse because of an impairment: the spouse claiming the spouse amount for
them adds {ref tax/personal/{year}/federal.json:credits.spouse.infirmAddition as=dollars} to it (line 30300), and what
the Canada caregiver amount for them
({ref tax/personal/{year}/federal.json:credits.caregiver.infirmAdult.amount as=dollars}, less their net income over
{ref tax/personal/{year}/federal.json:credits.caregiver.infirmAdult.reducedWhenIncomeExceeds as=dollars}) adds beyond it
(line 30425); Ontario gives nothing more for a spouse's infirmity. Ontario's low-income workers tax credit lowers
Ontario tax on employment income under about
{source "provincial low-income workers tax credit: $32,500 plus $875 at 5%": $50,000}; the Ontario tax reduction removes
it for low incomes ({ref tax/personal/{year}/on.json:taxReduction.basic as=dollars} twice plus
{ref tax/personal/{year}/on.json:taxReduction.perDependant as=dollars} for each child 18 or under and each infirm
dependant or dependant with the disability credit for whom some amount is left after their income, and a spouse whose
disability amount transfers, less the tax): a couple's dependants on the higher net income's return, otherwise on the
return of the one claiming them (a spouse who died in the year leaves the survivor single for it).

### Alternative minimum tax

When it's more than regular tax (usually a year of large gains):
{ref tax/personal/{year}/federal.json:minimumTax.taxRate as=percent} of income with all of the regular gains,
{ref tax/personal/{year}/federal.json:minimumTax.giftedSecuritiesInclusionRate as=percent} of capital gains on gifts of
publicly listed securities (netted against any current-year regular net capital loss), dividends without the gross-up,
and {ref tax/personal/{year}/federal.json:minimumTax.deductionsDisallowedShare as=percent} of disallowed deductions
(union dues, non-commission employment expenses, disability supports, moving expenses, child care, carrying charges,
enhanced CPP, and non-capital losses), with the U.S. social security deduction for receiving them since before 1996
added back (the treaty's exempt share stays deducted), above
{ref tax/personal/{year}/federal.json:brackets[3].from as=dollars} in 2026, less half the credits; Ontario adds the
share of the difference its lowest rate ({ref tax/personal/{year}/on.json:creditRate as=percent}) is of the federal
rate, and a year paying it gets no Ontario tax reduction or low-income workers tax credit. It's recovered in the next
seven years when regular tax is higher: enter the carryover from your notice of assessment by the year each amount was
paid, as the law counts the seven years from it; one paid more than seven years before the year has expired.

### The results {#personal-tax-results}

Each person's return by its lines. *Total income* has dividends grossed up (line 12000), the taxable half of the net
gain (line 12700; on a final return a net loss, negative, comes off other income) and the pension split, received (+) or
given (−): a split moves taxable income, not money, so the spouse who receives it pays its tax from the household's
after-tax income. Split income (TOSI, line 23200) is deducted there and taxed on its own at the top rate less the
dividend credit (T1206). The OAS recovery tax is deducted from income and added to the tax; *Net income* (line 23600) is
what it and income-tested benefits read. Losses of other years come off taxable income (lines 25200 and 25300); what's
left is carried into next year. The provincial tax is its Form 428, with what the province adds or takes off (in Ontario
its surtax, tax reduction, health contribution and low-income workers tax credit). Minimum tax (T691) is already in the
dividend, foreign tax and donation credits and the amounts transferred from a spouse (Schedule 2); it's recovered in the
next seven years. CPP is the base contribution (a credit) and the first and second additional ones (a deduction; T4
boxes 16 and 16A); the employer pays as much CPP as the employee and {ref ei/{year}.json:employerFactor} times their EI,
a cost of the pay, not taken from it. The *Canada workers benefit* (line 45300, Schedule 6, ITA s. 122.7) is paid to
someone with a salary and a low net income, and the disability supplement to one who may claim the disability amount: a
share of the salary over a threshold, up to a maximum, less a share of net income over another, a couple's together (the
lower salary's net income less up to
{ref tax/personal/{year}/federal.json:workersBenefit.secondaryEarnerExemption as=dollars}), the basic amount on one
return. It isn't a credit against the tax: it comes off the balance, refunded where it's more. A full-time student for
more than 13 weeks in the year without an eligible child under 19 gets none (nor are they an eligible spouse for the
other's return). Someone who dies before July 1 gets none. Advances already paid on it (RC210) are added back on line
41500, up to the year's benefit. The *refundable medical expense supplement* (line 45200, the Federal Worksheet, ITA s.
122.51) is paid the same way to someone 18 or older with employment income, net of union dues and employment expenses,
of at least {ref tax/personal/{year}/federal.json:medicalExpenseSupplement.incomeFloor as=dollars}:
{ref tax/personal/{year}/federal.json:medicalExpenseSupplement.rate as=percent} of the medical expenses allowed (line
33200; in a year of death the amount the final return's own figures allow, whatever it claims beside a separate return
of rights or things, whose claim never counts) and the disability supports deduction (line 21500), up to
{ref tax/personal/{year}/federal.json:medicalExpenseSupplement.maximum as=dollars}, less
{ref tax/personal/{year}/federal.json:medicalExpenseSupplement.reductionRate as=percent} of family net income (a
spouse's counting where the two live together at the year's end, neither dying in it) over
{ref tax/personal/{year}/federal.json:medicalExpenseSupplement.incomeThreshold as=dollars}; each spouse may have one.
Where the tax engine chooses an election (a pension split, a separate return), it compares the tax less every payment
the returns deem: the workers benefit, the supplement and the province's refundable credits. Ontario's *CARE credit*
(the childcare access and relief from expenses tax credit) is refundable the same way, on line 47900: a share of the
child care expenses deduction (line 21400) on the return that claims it, by family income (each one's net income with
that deduction, split income and the OAS recovery added back, the spouse's with it):
{ref tax/personal/{year}/on.json:care.bands[0].rate as=percent} up to
{ref tax/personal/{year}/on.json:care.bands[1].over as=dollars}, then
{ref tax/personal/{year}/on.json:care.stepRate as=percent} less for each step of
{ref tax/personal/{year}/on.json:care.bands[1].step as=dollars},
{ref tax/personal/{year}/on.json:care.bands[2].step as=dollars} and above
{ref tax/personal/{year}/on.json:care.bands[3].over as=dollars}
{ref tax/personal/{year}/on.json:care.bands[3].step as=dollars} or part of one, to nothing past
{source "provincial childcare credit statute: 0.51 less 0.02 for each $3,600 over $60,000": $150,000}. It isn't indexed.
*After tax* is the income received less CPP, EI and income tax, plus the Canada workers benefit and the medical expense
supplement; the average rate is income tax over taxable income. In a year of death the totals count every return filed
for the person: the income received has the salary owed at death in it, and the household's income tax and after tax
take a rights or things return's tax with the final return's (each person's own *Income tax* is the final return's line
43500, the separate return's tax on a row of its own).

### Marginal rate

The tax on the next {source "the step a marginal rate is measured over": $100} of ordinary income, including any OAS
recovery tax.

## Fields

- `PersonalTaxRequest.year`: the tax year.
- `PersonalTaxRequest.couple`: false for two who are not a couple (separated, or not yet in a union), each with only
  their own credits; true when empty.
- `PersonalTaxRequest.precedingYears`: up to three of the years before this one, each as last assessed (its own
  request), so the calculator reassesses them for the losses this year carries back (ITA s. 111(1)(a), (b), s.
  152(6)(c)) and a final return's gifts (`giftsClaimedInYearBefore`), and each later one with the gifts, the minimum tax
  carryover and the unused tuition the years before it now carry on: each year reassessed is given with each person's
  gifts claimed (line 34000) and total payable before and after, and the change (negative: refunded). This year's own
  carry-ins are given as the year before was last assessed: the calculator files this year with what that year,
  reassessed, now carries on, so the response is this year after its carry-backs.
- `PersonalTaxRequest.Taxpayer.netCapitalLosses`: the net capital losses of other years not yet applied, by the year of
  each loss (a balance a year, as CRA keeps them: T4037 ch. 5), each the allowable part at its year's inclusion rate:
  one-half for every year since 2001, and before 1988. Line 25300 claims them at this year's rate, the oldest first, and
  the response's `netCapitalLosses` gives what's left of each, this year's own loss among them. A loss year from 1988 to
  2000 (another rate), this year, or more than three years after it is refused.
- `PersonalTaxRequest.Taxpayer.pre1986CapitalLossBalance`: your pre-1986 capital loss balance available for the year
  (T4037 ch. 5; ITA s. 111(8)): the net capital losses you had before May 23, 1985 not yet applied, less the capital
  gains deductions you claimed since, as your records or the Form T1436 chart for line 25300 give it; at most the
  `netCapitalLosses` of loss years before 1986. With it, line 25300 takes off other income what the losses leave past
  this year's taxable gains, up to the least of
  {ref tax/personal/{year}/federal.json:pre1986CapitalLossLimit as=dollars} and the balance (s. 111(1.1)(b)); not in the
  year of death or the year before, when the losses come off any income. The response's `carriedForward` gives next
  year's balance. Nil when empty.
- `PersonalTaxRequest.Taxpayer.nonCapitalLosses`: the non-capital losses of other years not yet applied, by the year of
  each loss (a balance a year), as your notice of assessment shows them. Line 25200 claims them after the net capital
  losses, the oldest first, and the response's `nonCapitalLosses` gives what's left of each, this year's own loss among
  them. A loss can be claimed in the 20 years after its own (ITA s. 111(1)(a)): one older, or from before 2006, has
  expired, and what's left of one 20 years old at this year's end expires then; the response's `carriedForward` gives
  what expired. This year, or a year more than three after it, is refused.
- `PersonalTaxRequest.Taxpayer.netCapitalLossForYearClaimed`: in the year of death or the year before, how much of this
  year's own net capital loss (Schedule 3 line 19900) this year deducts on line 25300 against any income, after the net
  capital losses of earlier years (ITA s. 111(2)); the rest can go back to the three years before on the T1A. Left out,
  the calculator chooses it with the carry-back: this year is one more place for the loss, which goes where it gives
  back the most tax a dollar, and what gives nothing back anywhere is claimed this year, up to the income left. With the
  T1A's net capital lines given, this year claims what they leave. Refused for anyone else.
- `PersonalTaxRequest.Taxpayer.capitalLossesTransferred`: on the final return, the estate's capital losses the legal
  representative elects to make the deceased's (ITA s. 164(6)(c)), in full, as the estate's T3 Schedule 1 line 1646
  gives them: they're capital losses of the year of death, and no earlier year may deduct them (s. 164(6)(f)): the T1A's
  net capital lines may carry back no more than the year's net capital loss would be without them. Refused for anyone
  not dying this year.
- `PersonalTaxRequest.Taxpayer.terminalLossTransferred`: on the final return, the part of the estate's terminal loss (a
  class of depreciable property it wholly disposed of) the legal representative elects to deduct on it (ITA s.
  164(6)(d)), as the election letter gives it, where the business or property the class was used in has no income on
  this return (a business, a building no longer rented): a loss from that source, on line 23200. A rental property's
  whose rents are on line 12600 is `rentalTerminalLossTransferred`. No earlier year may deduct it (s. 164(6)(f)): the
  T1A's non-capital lines may carry back no more than the year's non-capital loss would be without the estate's losses.
  Refused for anyone not dying this year.
- `PersonalTaxRequest.Taxpayer.rentalTerminalLossTransferred`: on the final return, the part of the estate's terminal
  loss on a class of the rental property whose rents are on line 12600 the legal representative elects to deduct on it
  (ITA s. 164(6)(d)): deducted in computing the rental income, as the T776 takes it, so line 12600 is the rental income
  given less it, a rental loss past the rents. Give `rentalIncome` as first filed. No earlier year may deduct it (s.
  164(6)(f)). Refused for anyone not dying this year.
- `PersonalTaxRequest.Taxpayer.lossCarryback`: Form T1A: the year's non-capital loss (lines 66270, 66260, 66250) and net
  capital loss (lines 66380, 66370, 66360: Schedule 3 line 19900's, at this year's inclusion rate; the year it goes to
  deducts it at its own) to carry back to the first, second and third year before. Left out for a kind, with
  `precedingYears`, the losses are chosen for you (`PersonalTaxPolicy.lossCarryBack`); without them none are carried
  back. With `precedingYears`, lines past the year's loss, to a year the person did not file in, or by a person who died
  in one of them, are refused; without them the lines past the loss are cut, with a warning.
- `PersonalTaxPolicy.lossCarryBack`: how the losses a T1A leaves out are carried back to `precedingYears`: each time to
  the year giving the household back the most tax a dollar of the loss it deducts, as much as it deducts, and only where
  it gives some (`MOST_TAX_A_DOLLAR_FIRST`).
- `PersonalTaxRequest.Taxpayer.giftsMadeByThem`: on a final return, of the household's `donations` of the year, the
  gifts the person made before they died, from the receipts in their name: with their `ownGifts`, what the year before
  may claim (ITA s. 118.1(1) "total charitable gifts" (c)(i)(B)); the survivor's gifts of the year never go back. Each
  must have been made on or before the day of death, and each by one person. Nil when empty; refused on a person not
  dying, or where the dying people's together pass `donations`.
- `PersonalTaxRequest.Taxpayer.giftsClaimedInYearBefore`: on a final return, the year before's Schedule 9 line 34000 as
  reassessed for the gifts of the year of death (the year before must be in `precedingYears`, the person filing in it):
  its own and earlier years' gifts first, then the year of death's, all of its net income the limit (a claim past it is
  taken to it). The year before is reassessed with it (s. 152(6)(c), filed with Form T1-ADJ by the final return's due
  date), every other claim in it as assessed, and this year is filed with what went back taken out of its gifts. Refused
  for a person who died in a preceding year (nor chosen for one), below the year before's claim as last assessed
  (lowering one is another request, s. 152(4)), above it with no gifts of the year of death, past what it may claim, or
  past what it may take, each gift deducted once (the earlier gifts this year's returns claimed stay with them). Left
  out, it is chosen (`PersonalTaxPolicy.giftsCarriedBack`).
- `PersonalTaxRequest.Taxpayer.estateGifts`: the gifts of the person's graduated rate estate (a gift by their will is
  the estate's, ITA s. 118.1(5)) that the legal representative brings to this return, from the estate's receipts: one
  made within 60 months of the death, of property the estate took on it (s. 118.1(5.1)), may be claimed on the final
  return or the year before instead of the estate's T3 (s. 118.1(1) "total charitable gifts" (c)(i)(C)). Only this
  return claims them, never the spouse's, and its claim takes them after every other gift it can take (s. 118.1(2.1)); a
  final return's carried back to the year before go after the year of death's own. What the returns leave is in
  `carriedForward.estateGifts`, the estate's to claim on its T3. Nil when empty; refused on a return that is neither a
  final return nor the year before one (`diesNextYear`).
- `PersonalTaxPolicy.giftsCarriedBack`: how a final return's gifts are carried back where `giftsClaimedInYearBefore` is
  left out: this year's returns claim first, as with none carried back; of the person's gifts they leave, the year
  before claims as much as its federal tax can use, up to its limit, never taking what this year claimed nor what a
  claim given for the other person needs; this year is then filed again with what is left, its minimum tax carryover
  chosen again (`YEAR_OF_DEATH_FIRST`). Where the person's gifts then left are lost, the year before's claim rises past
  its federal tax (`PersonalTaxPolicy.giftsClaimed`).
- `PersonalTaxPolicy.giftsClaimed`: how a return's Schedule 9 line 34000 is chosen where `giftsClaimed` is left out: the
  least whose credit takes the federal tax the other credits leave, up to its limit, so the rest carries forward
  (`LEAST_TAX`). A final return whose year before is in the request claims more where the gifts it then leaves are lost
  (its own, the household's with no survivor, and those expiring at the year's end): the province's credit is on the
  gifts the federal claim uses (ITA s. 118.1(3) and provincial tax law), so the claim rises to the least that leaves the
  provincial tax least too, after the year before's carry-back; then the separate return of rights or things' claim and
  the year before's (`giftsClaimedInYearBefore`; of the household's gifts of the year, only those the person made) rise
  the same way. `UP_TO_THE_FEDERAL_TAX` never claims past the federal tax: for a filing whose gifts left a later filing
  of the same final return still claims.
- `PersonalTaxRequest.inflationRate`: the yearly growth of the amounts and brackets for a year past the latest reference
  data; nil when empty.
- `PersonalTaxRequest.Taxpayer.birthDate`: the taxpayer's birth date, from which their age on December 31 is worked out
  when age is empty; for one dying in the year before their birthday, their age at death (the age the Act's "has
  attained ... before the end of the year" reads).
- `PersonalTaxRequest.Taxpayer.age`: their age on December 31 (at death, for one dying in the year); worked out from the
  birth date when empty.
- `PersonalTaxRequest.Taxpayer.usSocialSecurityBenefits`: the U.S. social security benefits received in the year (Form
  SSA-1099's net benefits, in Canadian dollars), on line 11500. The treaty exempts them from U.S. tax, so the foreign
  tax credit leaves them out (ITA s. 126(9)(a)(iii), tax-exempt income), but for a part a U.S. state taxes
  (`usSocialSecurityBenefitsStateTaxed`).
- `PersonalTaxRequest.Taxpayer.usSocialSecurityStateTaxPaid`: the income tax a U.S. state levied on those benefits (a
  U.S. citizen keeping a state domicile; the treaty covers only the U.S. federal tax), in Canadian dollars, given with
  `usSocialSecurityBenefitsStateTaxed`. Less
  {ref tax/personal/{year}/federal.json:usSocialSecurityExemptRate as=percent} of it, the part falling on the benefits'
  exempt share, it is credited with the other foreign tax, never deducted.
- `PersonalTaxRequest.Taxpayer.usSocialSecurityBenefitsStateTaxed`: the part of the benefits that state taxed, at most
  the benefits, given with its tax (ITA s. 126(6)(c)). Less its
  {ref tax/personal/{year}/federal.json:usSocialSecurityExemptRate as=percent} exempt share, it counts as U.S. income
  for the foreign tax credit; the rest of the benefits stays out.
- `PersonalTaxRequest.Taxpayer.usSocialSecurityBenefitsSinceBefore1996`: true where they have lived in Canada and
  received U.S. social security benefits in every year since before 1996, or they are the surviving spouse of someone
  who had and have lived in Canada since the death, the benefits received by one of them every year since before 1996:
  line 25600 then deducts {ref tax/personal/{year}/federal.json:usSocialSecurityDeductionRate as=percent} of them more.
- `PersonalTaxRequest.Taxpayer.province`: the province they lived in on December 31, whose tax applies.
- `PersonalTaxRequest.Taxpayer.infirm`: whether they are infirm, so that a spouse claiming the spouse amount for them
  adds the infirmity amount (s. 118(1)(a) C) and the caregiver amount past it (s. 118(1)(d)(ii)(A), (e): line 30425).
- `PersonalTaxRequest.Taxpayer.eiExempt`: whether no EI premiums are paid on their employment (for example an
  owner-manager above the voting-share limit).
- `PersonalTaxRequest.Taxpayer.disabledMonths`: the months of the year (1 for January) a CPP or QPP disability pension
  was payable for, as Schedule 8 Part 2 counts them: no CPP on the pay received in them, and the year's maximums and
  basic exemption cut to the other months. With them, give the pay received in the other months (pensionable earnings)
  and the months CPP applied, or a birth date to count them from.
- `PersonalTaxRequest.Taxpayer.cppElectedToStop`: the month they gave their employer Form CPT30 to stop contributing
  (from the day after the 65th birthday to the day before the 70th, as the form has it, receiving a CPP retirement
  pension), in effect from the next month. In that year give the pay received through that month (pensionable earnings)
  and the months CPP applied, or a birth date: the year's maximums and basic exemption are those of the months before
  the election's. One made in an earlier year and not revoked leaves the year's pay without CPP.
- `PersonalTaxRequest.Taxpayer.cppElectionRevoked`: the month they gave their employer Form CPT30 Part D, revoking an
  election to stop made in an earlier year: contributions start again the next month. In that year give the pay received
  after that month (pensionable earnings) and the months CPP applied, or a birth date: the year's maximums and basic
  exemption are those of the months after the revocation's, to the month of the 70th birthday.
- `PersonalTaxRequest.Taxpayer.cppRetirementPensionFirstPayment`: the month their CPP or QPP retirement pension was
  first paid for. In that year the CPP basic exemption is that of the months before it, increased where the pay passes
  those months' share of the maximum pensionable earnings, by at most the months it was paid for while still
  contributing; give a birth date with it. It can't be before the month after the 60th birthday's.
- `PersonalTaxRequest.Taxpayer.basicAdvancedWorkersBenefit`: the basic Canada workers benefit advances paid to them for
  the year (box 10 of their RC210 slip). Of a couple, the return that claims the basic benefit adds back both spouses'
  (Schedule 6 lines 44 and 45, up to its benefit, line 41500).
- `PersonalTaxRequest.Taxpayer.advancedWorkersBenefitDisabilitySupplement`: the disability supplement advances paid to
  them for the year (box 11 of their RC210 slip), which their own return adds back (Schedule 6 line 47), whoever claims
  the basic benefit.
- `PersonalTaxRequest.Taxpayer.instalmentBasesLastYear`: last year's instalment bases, one for each tax, from last
  year's return: the prior-year option pays a quarter of each on each instalment day.
- `PersonalTaxRequest.Taxpayer.instalmentBasesYearBefore`: the year before last's, which the no-calculation option reads
  with last year's, tax by tax.
- `InstalmentBases.partI`: the federal tax, line 42000 less line 41800 (the advanced workers benefit, line 41500, in
  it); a trust's, its T3's line 47.
- `InstalmentBases.partI2`: the OAS recovery tax, line 42200.
- `InstalmentBases.partX5`: the tax on accumulated income payments from an RESP, line 41800.
- `InstalmentBases.provincial`: the province's tax as its own Act takes it (Ontario: line 42800 less the credits it
  deems paid on line 47900, negative where those credits pass the tax; a trust's, its provincial trust tax form line
  13460).
- `PersonalTaxRequest.Taxpayer.businesses`: each business carried on alone, its Form T2125 for the year.
- `PersonalTaxRequest.Taxpayer.selfEmployedContributionsLastYear`: last year's CPP contributions on self-employed
  earnings (its Schedule 8 Part 4 line 14 or Part 5 line 47): the prior-year option for this year's instalments.
- `PersonalTaxRequest.Taxpayer.selfEmployedContributionsYearBefore`: the year before last's, which the no-calculation
  option reads with last year's.
- `PersonalTaxRequest.T2125.name`: the business's name (Part 1).
- `PersonalTaxRequest.T2125.type`: business income (Part 3A, lines 13499 and 13500), professional income (Part 3B, lines
  13699 and 13700) or commission income (Part 3A, lines 13899 and 13900); left out, business income.
- `PersonalTaxRequest.T2125.grossSales`: gross sales, commissions or fees, GST/HST collected included (amount 3A; a
  professional's fees with work in progress, 3H).
- `PersonalTaxRequest.T2125.salesTaxAndAdjustments`: the GST/HST, provincial sales tax, returns, allowances, discounts
  and adjustments included in grossSales (3B or 3I).
- `PersonalTaxRequest.T2125.quickMethodTaxCollected`: under the quick method, the GST/HST collected on the sales it
  covers (3D or 3K).
- `PersonalTaxRequest.T2125.quickMethodTaxRemitted`: under the quick method, the GST/HST remitted at its rate (3E or
  3L); what's kept is income.
- `PersonalTaxRequest.T2125.reservesDeductedLastYear`: reserves deducted last year (line 8290).
- `PersonalTaxRequest.T2125.otherIncome`: other business income (line 8230).
- `PersonalTaxRequest.T2125.openingInventory`: opening inventory (line 8300); Part 3D, business or commission income
  only.
- `PersonalTaxRequest.T2125.purchases`: purchases in the year, net of returns, allowances and discounts (line 8320).
- `PersonalTaxRequest.T2125.directWageCosts`: direct wage costs (line 8340).
- `PersonalTaxRequest.T2125.subcontracts`: subcontracts (line 8360).
- `PersonalTaxRequest.T2125.otherCosts`: other costs of goods sold (line 8450).
- `PersonalTaxRequest.T2125.closingInventory`: closing inventory (line 8500).
- `PersonalTaxRequest.T2125.advertising`: advertising, the business part (line 8521).
- `PersonalTaxRequest.T2125.mealsAndEntertainment`: food, beverages and entertainment paid, the business part (a
  reasonable amount); line 8523 takes the deductible share of it.
- `PersonalTaxRequest.T2125.longHaulTruckDriverMeals`: a long-haul truck driver's food and beverages paid on eligible
  travel periods, the business part; line 8523 takes the larger share of it.
- `PersonalTaxRequest.T2125.badDebts`: bad debts (line 8590).
- `PersonalTaxRequest.T2125.insurance`: insurance (line 8690).
- `PersonalTaxRequest.T2125.interestAndBankCharges`: interest and bank charges (line 8710).
- `PersonalTaxRequest.T2125.businessTaxesLicencesAndMemberships`: business taxes, licences and memberships (line 8760).
- `PersonalTaxRequest.T2125.officeExpenses`: office expenses (line 8810).
- `PersonalTaxRequest.T2125.officeStationeryAndSupplies`: office stationery and supplies (line 8811).
- `PersonalTaxRequest.T2125.professionalFees`: professional fees, legal and accounting included (line 8860).
- `PersonalTaxRequest.T2125.managementAndAdministrationFees`: management and administration fees (line 8871).
- `PersonalTaxRequest.T2125.rent`: rent (line 8910), not a work space in the home's.
- `PersonalTaxRequest.T2125.repairsAndMaintenance`: repairs and maintenance (line 8960).
- `PersonalTaxRequest.T2125.salariesWagesAndBenefits`: salaries, wages and benefits paid, the employer's contributions
  included (line 9060).
- `PersonalTaxRequest.T2125.propertyTaxes`: property taxes (line 9180), not a work space in the home's.
- `PersonalTaxRequest.T2125.travelExpenses`: travel expenses (line 9200).
- `PersonalTaxRequest.T2125.utilities`: utilities (line 9220), not a work space in the home's.
- `PersonalTaxRequest.T2125.fuelCosts`: fuel, but for motor vehicles (line 9224).
- `PersonalTaxRequest.T2125.deliveryFreightAndExpress`: delivery, freight and express (line 9275).
- `PersonalTaxRequest.T2125.motorVehicleExpenses`: motor vehicle expenses, the business part, not their capital cost
  allowance (line 9281, Chart A).
- `PersonalTaxRequest.T2125.capitalCostAllowance`: the capital cost allowance claimed, the business part, not the work
  space's (line 9936, Area A).
- `PersonalTaxRequest.T2125.otherExpenses`: other expenses (line 9270).
- `PersonalTaxRequest.T2125.workSpaceInHomeExpenses`: a work space in the home that is your principal place of business,
  or used only for the business and regularly to meet clients: the business part of its heat, electricity, insurance,
  maintenance, mortgage interest, property taxes and other expenses (amount 7J). Without either condition, none of it is
  deductible: leave it out.
- `PersonalTaxRequest.T2125.workSpaceInHomeCapitalCostAllowance`: the work space's capital cost allowance, the business
  part (amount 7K).
- `PersonalTaxRequest.T2125.workSpaceInHomeCarriedForward`: what last year's T2125 carried forward (last year's amount
  7O, this year's 7L).
- `PersonalTaxRequest.Taxpayer.unionDues`: the year's annual union, professional or like dues (T4 box 44 and the
  receipts) deducted on line 21200 (ITA s. 8(1)(i)), less what the person was reimbursed or is entitled to be, and less
  any part levied, in effect, for a pension, annuity or insurance plan or for a purpose not related to the body's
  ordinary operating expenses (s. 8(5)). Deducted in computing employment income: past it, the excess is an employment
  loss of the year. Added back by half for minimum tax (T691).
- `PersonalTaxRequest.Taxpayer.disabilitySupportsDeduction`: disability supports deduction claimed on line 21500 (Form
  T929, ITA s. 64), deducted in computing net income and added back by half for minimum tax (T691 line 55).
- `PersonalTaxRequest.Taxpayer.movingExpenses`: moving expenses claimed on line 21900 for an eligible relocation (Form
  T1-M, ITA s. 62(1)), deducted in computing net income and added back by half for minimum tax (T691 line 56).
- `PersonalTaxRequest.Taxpayer.fullTimeStudentOver13Weeks`: whether they were enrolled as a full-time student at a
  designated educational institution for more than 13 weeks in the year (ITA s. 122.7(1) "ineligible individual" (b));
  unless they have an eligible child under 19 residing with them at year-end, they are ineligible for the Canada workers
  benefit and are not their spouse's eligible spouse.
- `PersonalTaxRequest.Taxpayer.diesNextYear`: whether they die the next year, so donations count up to all of net
  income, as in the year of death.
- `PersonalTaxRequest.Taxpayer.giftedSecuritiesCapitalGains`: capital gains realized on gifts of publicly listed
  securities to qualified donees (Form T1170 column 7 lines 68230 and 68250): nil regular taxable capital gain (ITA s.
  38(a.1)) and no {source "ITA s. 118.1(1)": 25%} B addition to the
  {ref tax/personal/{year}/federal.json:credits.donations.netIncomeLimitShare as=percent} net income donation limit,
  with {ref tax/personal/{year}/federal.json:minimumTax.giftedSecuritiesInclusionRate as=percent} included in adjusted
  taxable income for alternative minimum tax (s. 127.52(1)(d.1), Form T691 Part 1 lines 24 to 26; netted against
  current-year regular capital losses under s. 3(b)). Capital losses on gifted securities remain in `sharesGainOrLoss`.
- `PersonalTaxRequest.Dependant.age`: the dependant's age at the end of the year.
- `PersonalTaxRequest.Dependant.netIncome`: their net income, with any split income added back: the caregiver amount's
  income test reads income as if nothing were deductible under s. 20(1)(ww) (s. 118(4)(a.2)).
- `PersonalTaxRequest.Dependant.infirm`: whether they rely on the claimant by reason of impairment, for the caregiver
  amount (the child's under 18, else the adult's, reduced by their net income).
- `PersonalTaxRequest.SeparationIncome.income`: the income while married and not separated (line 23400 before the
  period's RRSP deduction and prorated OAS recovery, with any split income added back under s. 118(4)(a.2)), on which a
  separated spouse's amount is claimed.
- `PersonalTaxRequest.SeparationIncome.rrspPremiumsWhileMarried`: RRSP premiums paid while married and not separated
  (deducted up to the year's RRSP deduction, s. 146(5), when computing s. 118(1)(a) C.1).
- `PersonalTaxRequest.SeparationIncome.oasPensionWhileMarried`: OAS pension received while married and not separated,
  prorating the year's OAS recovery tax (s. 60(w), s. 180.2(2)) when computing s. 118(1)(a) C.1.
- `PensionSplitting.ShareOfTheMaximum.share`: the share of what the transferring spouse may move each year (the year's
  maximum share of their eligible pension income), between 0 and 1.
- `T3Slip.payerId`: the id of the trust that issued the slip, the same as the payer in the plan's other slips of its.
- `T5Slip.payerId`: the id of the corporation or payer that issued the slip.
