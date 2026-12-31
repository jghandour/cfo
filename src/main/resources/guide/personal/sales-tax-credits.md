---
title: "Sales tax credits"
order: 6
operations:
  - personal-benefit-sales-tax-credits
  - personal-benefit-sales-tax-credits-years
---

The sales tax credits calculator (the `personal-benefit-sales-tax-credits` tool and
`/api/v1/personal/benefit/sales-tax-credits`) works out a benefit year's (July to June) Canada Groceries and Essentials
Benefit (the GST/HST credit) and, in Ontario, the provincial sales tax and energy/property benefit (its Ontario sales
tax credit, energy and property tax credit and Northern Ontario energy credit) for a household, month by month: the
year's amount for the household as it stands in the month, what is paid for the month and on which day. The plan takes
the rent and property tax from the budget's expenses so marked.

Not covered: a benefit year before the first this has the amounts for (the error names it), another province's credit,
the exclusions and facts a plan never reaches, changes within a benefit year, and the provincial benefit's energy
credits' homes.

### You and your spouse

The credits are paid to one person of a couple, the one the Minister designates: you here. In Ontario the province's
credit goes to your spouse instead where your spouse is a senior at the end of the year the incomes are from and you
aren't. *Net income* is line 23600 of the year before the benefit year's July (July 2026 to June 2027 is worked out on
2025). *Adjusted income* is that as if nothing were deducted for split income (ITA s. 122.5(1)); left empty it is the
net income. Both credits are reduced on the two incomes together; the single supplement phases in on your own net
income. A person under 19 is paid only if married, in a common-law partnership or a parent who lives with their child:
*Married or a parent since* is the first day of either, left empty for neither.

### Province on December 31

Where you lived on the last day of the year the incomes are from; left empty, where you live now. Ontario's energy and
property tax credit asks that you lived in Ontario then.

### Spouses since, separated on

Your spouse counts only while you live together (ITA s. 122.5(1), s. 122.6): from the month after you married or became
common-law partners (*Spouses since*, empty when before the year) until the month of a separation, from the month after
its first day apart (one of 90 days or more because of a breakdown). Before and after, each of you is paid on your own
household. *Spouses since* can't be after either of you died.

### Your spouse claims the credits

Tick it when the Minister designates your spouse for the couple (ITA s. 122.5(5)): while you live together the credits
are your spouse's (Ontario's still yours if you are its senior), and the result shows only your own months', as your
spouse's own request would show theirs.

### Died on, left Canada on, back in Canada on

One who died before a month, or who is living abroad at its beginning, isn't counted for it and isn't paid for it (ITA
s. 122.5(2)(a), (c)): leaving or dying during a month counts from the next. Leave them empty for neither.

### Children under 19

Each child who lives with you and is under 19 at the beginning of a month counts for that month, so the credits fall in
the month of a child's 19th birthday unless it is the 1st. *Lives with*: a child living with your spouse counts only
while your spouse does (living with you, alive, in Canada); *Child of both*: a child of you both stays with whichever of
you remains once the other dies or leaves Canada (not after a separation: then it stays with the one it lives with).
*Lives with them in*: the runs of months the child lives with the parent it's listed under, where in some it lives with
its other parent alone; none: every month. *Shared custody*: the runs of months the child lives with you and the other
parent equally, at their beginning; each credit for such a month is then the average with and without the child. A run's
*to* left empty has no end. *Eligible dependant*: whether a parent without a spouse could claim the amount for an
eligible dependant for the child for the year the incomes are from, which gives the child the spouse's amount; left to
*If born by then*, it is yes for a child born by that year's end. *Died*: the day a child died; it isn't counted from
the next quarter or month on (ITA s. 122.5(2)(a)), but Ontario's energy and property and Northern Ontario energy credits
count one who died after the year the incomes are from as if alive for the rest of the benefit year under provincial tax
law, its runs after the death read as they would have been.

### From, to

The months shown, as YYYY-MM; left empty, July to June. What is paid at once is shown in the month it is paid.

### What is paid

The federal benefit is paid in July, October, January and April, a quarter each, or the year's all in July when a
quarter would be too small; the province's monthly with its provincial benefit, or all in July when the year's is small.
January 2026 also pays the one-time additional payment (ITA s. 122.5(3.004)), shown in the month's paid and on its own
as its additional payment. The law rounds neither a month nor the year, so each payment is the year's running total to
the cent less what was paid before it (a convention): equal months can differ by a cent, and what the year pays adds up
to its total. *Inflation* indexes a benefit year the tables don't have yet.

### Provincial credit at once

Ontario pays a year of its combined provincial benefit (all three of its credits) over
{ref benefits/credit/{year}/on.json:smallAnnualAmount as=dollars} at once at its end (in June) to one who asked for it
in their return for the year the incomes are from, unless they die or stop living in the province during the year, which
cancels the request (s. 103.3(3.3)): it is then paid monthly. Tick it for whichever of you asked; it matters for the one
the province pays. A year of {ref benefits/credit/{year}/on.json:smallAnnualAmount as=dollars} or less is paid at once
in its first month with a credit over half a cent (a convention: the province's regulation leaves the month to the
administration), {ref benefits/credit/{year}/on.json:minimumSinglePayment as=dollars} if it is under
{ref benefits/credit/{year}/on.json:minimumSinglePayment as=dollars}, nothing if it is
{ref benefits/credit/{year}/on.json:nilAnnualAmount as=dollars} or less.

### Paid on an earlier assessment

Optional, for a base year that has been reassessed: what the earlier assessment paid of the Groceries and Essentials
Benefit and of the province's benefit for the months shown (*From, to*), from your notice of redetermination. The result
then shows what is overpaid: what was paid less what those months now pay on the new income. The federal benefit's is
owed to the Receiver General from the day it was refunded, without interest (ITA s. 160.1(1)); Ontario's is repaid
unless it is {ref benefits/credit/{year}/on.json:repaymentThreshold as=dollars} or less for the year under provincial
tax law. A negative amount is what is owed to you. The plan leaves it empty, the year as first paid, and works out a
reworked base year's overpayment itself (its year's overpayments).

### Your home in the year before {#credits-home}

What you paid for your principal residence in the year the incomes are from, for the part of the year it was your home
in the province: *Rent paid* (meals and board left out) and *Property tax paid* (the municipal and school taxes on a
home you owned). Of a couple, each enters their own: the credits read your own payments and your spouse's for the months
you were spouses (living together at the month's beginning, both alive and in Canada, under provincial tax law). Spouses
for only some of that year's months, each says what of their rent and property tax was paid in those months (*Rent paid
while spouses*, *Property tax paid while spouses*). A spouse the request doesn't name, who died or from whom you
separated during that year, gives *Former partner's rent* and *property tax*: what they paid for your home for the
months you were spouses, which count as yours. *No home on December 31*: you had no principal residence in Ontario on
that year's last day, which the energy and property tax credit asks (s. 103.9(2) para. 4). In Ontario the occupancy cost
is the property tax and {ref benefits/credit/{year}/on.json:rentShare as=percent} of the rent (s. 98(2)), plus
{ref benefits/credit/{year}/on.json:studentResidenceCost as=dollars} for a *Student residence*. The energy and property
tax credit is an energy amount (up to {source "provincial energy credit base amount": $200}, indexed:
{ref benefits/credit/{year}/on.json:residenceAmounts.energy as=dollars} for July 2026), from the occupancy cost (less
the student's {ref benefits/credit/{year}/on.json:studentResidenceCost as=dollars}), the *Home energy on a reserve* paid
and {ref benefits/credit/{year}/on.json:longTermCareShare as=percent} of what a *Long-term care home* charged for your
accommodation; and a property tax amount (up to {source "provincial property tax credit base amount": $700}, indexed:
{ref benefits/credit/{year}/on.json:residenceAmounts.propertyTax as=dollars}, a senior's
{source "provincial senior property tax credit base amount": $825}:
{ref benefits/credit/{year}/on.json:residenceAmounts.seniorPropertyTax as=dollars}), less
{ref benefits/credit/{year}/on.json:energyAndPropertyRate as=percent} of the family's adjusted income over a threshold
(s. 103.9, 103.10). *In Northern Ontario*: your home was there on December 31, which adds the Northern Ontario energy
credit ({source "provincial northern energy credit single base amount": $130} for one person,
{source "provincial northern energy credit family base amount": $200} for a family, indexed:
{ref benefits/credit/{year}/on.json:residenceAmounts.northernSingle as=dollars} and
{ref benefits/credit/{year}/on.json:residenceAmounts.northernFamily as=dollars}, less
{ref benefits/credit/{year}/on.json:northernRate as=percent} of income over a threshold, s. 103.12) for each month you
live there; *Left Northern Ontario on* ends it from the next month. *Senior homeowners' grant*: a senior who received
the grant (s. 104.1) for the year the incomes are from has the credit reduced by what the grant for the next year
(*Senior homeowners' grant, next year*) and the credit together pay over the occupancy cost (s. 103.10(6)). The credits
count a child under 18 (one turning 18 after that year's end counts all year) and the spouse at that year's end for all
12 months (s. 103.5, 103.6); each is twelve times the month's.

### Your spouse's home, applies for the home credits {#credits-spouse-home}

Your spouse's own rent, property tax and the rest, as for you. Of a couple at that year's end only one has the energy
credits: the one who received the senior homeowners' grant, else the senior when only one of you is (s. 103.11(2),
103.13), else the one who applies (*Applies for the home credits*); left to *As the province designates*, the one
Ontario's sales tax credit goes to. The result shows who each month's sales tax credit goes to; what each of you is paid
is *Paid* and *To your spouse*.

## Fields

- `SalesTaxCreditCalculator.SalesTaxCreditsRequest.benefitYear`: the benefit year (July to June), named by the year its
  July is in; the year the current month is in when empty.
- `SalesTaxCreditCalculator.SalesTaxCreditsRequest.cohabitingFrom`: the day the couple became spouses or common-law
  partners, qualified relations from the beginning of each month after it (ITA s. 122.5(1)); empty: before the benefit
  year.
- `SalesTaxCreditCalculator.SalesTaxCreditsRequest.separated`: the first day they lived apart because of a breakdown,
  for at least 90 days (s. 122.6 "cohabiting spouse or common-law partner"); no qualified relation from the month after.
  Empty: not separated.
- `SalesTaxCreditCalculator.SalesTaxCreditsRequest.spouseDesignated`: whether the Minister designates the spouse of the
  couple for the federal credit (s. 122.5(5)); the response then holds the individual's own months only. Empty: the
  individual is the one designated.
- `SalesTaxCreditCalculator.SalesTaxCreditsRequest.spouseClaimsResidenceCredits`: whether the spouse applies for the
  province's credits on their residence's cost, where the province leaves the choice to the couple; empty: as the
  province designates.
- `SalesTaxCreditCalculator.SalesTaxCreditsRequest.firstMonth`: the first month asked for; the benefit year's July when
  empty.
- `SalesTaxCreditCalculator.SalesTaxCreditsRequest.lastMonth`: the last month asked for; the benefit year's June when
  empty.
- `SalesTaxCreditCalculator.SalesTaxCreditsRequest.inflationRate`: the yearly growth of the amounts and thresholds for a
  benefit year past the published tables; nil when empty.
- `SalesTaxCreditCalculator.SalesTaxCreditsRequest.Person.birthDate`: the person's birth date, for the age tests of the
  province's credits and the single supplement.
- `SalesTaxCreditCalculator.SalesTaxCreditsRequest.Person.province`: where they live, the province whose credit is paid
  with the federal one.
- `SalesTaxCreditCalculator.SalesTaxCreditsRequest.Person.baseYearProvince`: the province they resided in on the base
  year's last day, which the province's credits on a home ask; the province when empty.
- `SalesTaxCreditCalculator.SalesTaxCreditsRequest.Person.adjustedIncome`: their income for the base year as if nothing
  were deductible under paragraph 20(1)(ww) or included for split income (s. 122.5(1) "adjusted income"); the net income
  when empty.
- `SalesTaxCreditCalculator.SalesTaxCreditsRequest.Person.marriedOrParentSince`: the first day they were married or in a
  common-law partnership, or a parent living with their child (s. 122.5(1) "eligible individual" (b)); empty: never.
- `SalesTaxCreditCalculator.SalesTaxCreditsRequest.Person.died`: the day they died, after which they are no eligible
  individual or qualified relation (s. 122.5(2)(a)); empty: alive.
- `SalesTaxCreditCalculator.SalesTaxCreditsRequest.Person.leftCanada`: the day they left Canada to live abroad; a
  non-resident from the next month until they return, so no eligible individual or qualified relation (s. 122.5(2)(c)).
  Empty: resident throughout.
- `SalesTaxCreditCalculator.SalesTaxCreditsRequest.Person.returnedToCanada`: the day they came back to live in Canada
  after leaving; empty: not back.
- `SalesTaxCreditCalculator.SalesTaxCreditsRequest.Person.singlePayment`: whether they asked, in their return for the
  base year, to have the province's credit for the 12 months paid at once at their end, where the province's act allows
  it.
- `SalesTaxCreditCalculator.SalesTaxCreditsRequest.Child.birthDate`: the child's birth date, which sets the months they
  are under 19 and count.
- `SalesTaxCreditCalculator.SalesTaxCreditsRequest.Child.died`: the day the child died; not counted for a month after
  it, but where the province's credits on a home keep one who died after the base year. Empty: alive.
- `SalesTaxCreditCalculator.SalesTaxCreditsRequest.Child.childOfBoth`: whether the request's other person is the child's
  parent too; the child then lives with them once the person it is listed under has died or left Canada.
- `SalesTaxCreditCalculator.SalesTaxCreditsRequest.Residence.rent`: rent paid for the principal residence in the base
  year, meals and board left out.
- `SalesTaxCreditCalculator.SalesTaxCreditsRequest.Residence.propertyTax`: municipal property tax paid for a residence
  they owned.
- `SalesTaxCreditCalculator.SalesTaxCreditsRequest.Residence.heldAtYearEnd`: whether they had a principal residence in
  the province on the base year's last day.
- `SalesTaxCreditCalculator.SalesTaxCreditsRequest.Payments.rent`: rent paid for the residence by the person.
- `SalesTaxCreditCalculator.SalesTaxCreditsRequest.Payments.propertyTax`: municipal property tax paid for the residence
  by the person.
- `SalesTaxCreditCalculator.SalesTaxCreditsRequest.Refunded.provincialBenefit`: what an earlier assessment paid of the
  province's benefit for the same months, repayable by the province's own Act.
- `OntarioResidence.leftNorth`: the day they moved out of Northern Ontario: no longer resident there at the beginning of
  each month after it (s. 103.12(2)). Empty: they did not.
- `MonthPeriod.from`: the first month of the run, from its beginning.
- `MonthPeriod.to`: the last month of the run, to its end; empty: no end.
