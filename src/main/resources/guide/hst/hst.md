---
title: "HST"
order: 1
operations:
  - hst
  - hst-years
---

The HST calculator (the `hst` tool and `/api/v1/hst`) compares the regular method with the quick method for a year:
enter taxable sales and the expenses and capital purchases you paid HST on, all before HST (*Real property purchases*,
apart from the other capital purchases; *Passenger vehicles* and *Zero-emission passenger vehicles*, each one's cost
apart from the capital purchases and the year it was bought, its input tax credit claimed this year: the credit is only
on the capital cost limit for a vehicle bought that year,
{ref tax/passenger-vehicles.json:capitalCostLimits[8].amount as=dollars} before tax from 2025
({ref tax/passenger-vehicles.json:zeroEmissionCapitalCostLimits[2].amount as=dollars} zero-emission from 2023), less in
earlier years, under every method (a zero-emission vehicle is one bought after March 18, 2019 and before 2034);
*Exports*, the year's zero-rated sales, apart from the taxed ones: they count towards the quick and simplified methods'
limits but not towards how often returns are filed, and the quick method remits nothing on them; *Basic grocery sales*,
the year's zero-rated groceries, also apart: they count towards every limit and towards how often returns are filed, but
the quick method remits nothing on them nor counts them in the goods rate's test; *Real property sold to registrants*,
the part of the real property sales whose buyer is registered and pays the HST to CRA itself, so no method collects it).
The quick method is for businesses with up to {ref tax/hst/on.json:quickMethod.maximumAnnualSupplies as=dollars} of
sales including HST, over the four fiscal quarters before the year (for an election starting this year, or those before
them: *The 4 quarters before those*, either within the limit will do; a business that hasn't carried on its business all
of the last year elects on what it expects, so leaves last year's empty; *Quick method election takes effect*, the day
on the election form: one before the year (already using the quick method) tests only last year, and over the limit
keeps the method to the end of the first quarter holding a whole return period (the first, or after an annual period cut
short with the second or third quarter, the quarter after it), the regular method after (in a first quarter at *Last
period's quick method rate*, the rate it had just before the year); filing annually all year, it ended with last year;
either way it isn't in effect next year. *Election tested on* (`electionThresholdPeriods`), up to 40 periods, with each
one's *Days*: the revenue including HST of the earlier periods the election was tested on, oldest first (the 4 quarters
it was filed on, then each year since but last year), each counted over a year of 365 days (a period of 366 days counts
× 365 / 366); any over the limit means the election ended before the year, so none is in effect. One taking effect in
the year, on the first day of a return period, is tested on the four quarters ending in either of the two before its own
(*Revenue ... quarters before the year*, the five before it, with this year's by month as given), either within the
limit doing, and the quick method covers the return periods from that day, the regular method those before, without the
year's credit; *Quick method revoked from* ends it the day before (a year after it took effect at the earliest), the
periods from it by the regular method, and in the first quarter at last period's rate; it isn't in effect next year.
Left empty, the quick method is worked as an election taking effect on the year's first day) (*Last 4 quarters'
revenue*: taxable sales wherever made, exports in, without sales of real property or capital assets, with the HST on
them; empty tests this year's sales without the business's own sales of real property and capital assets, *Real property
sales* and *Capital asset sales*, the parts of its sales that are, and its exports), with associated businesses' sales
and the HST on them (*Associated businesses' sales*, before HST, and *Associated businesses' HST*; empty takes the
province's rate on their sales), without their sales of capital assets (*Associated businesses' capital asset sales*,
the part of their sales that is) and of real property (*Associated businesses' real property sales*: land or buildings
they hold for sale; real property they hold as capital property isn't in their sales at all). Under it the business
remits a share of its revenue including HST, less a credit of {ref tax/hst/on.json:quickMethod.creditRate as=percent} on
the first {ref tax/hst/on.json:quickMethod.creditOnFirst as=dollars}, and keeps the rest of the HST it charged; its own
sales of real property and capital assets aren't in that revenue, the HST on them remitted in full. What it keeps is
taxable income, so what the method saves is too. A business buying goods to resell remits at the lower goods rate when
what it paid for them with their tax (basic groceries out) is at least
{ref tax/hst/on.json:quickMethod.goodsForResaleMinimumShare as=percent} of its revenue with tax over the same period,
else at the services rate (still the quick method): only its own sales made in Canada count there, exports in but basic
groceries and sales of its real property and capital assets out. The period is last fiscal year for an election already
in effect, else the four quarters the election was filed on; both figures are that period's, given together. It also
says whether the simplified method for input tax credits is open (up to
{ref tax/hst/on.json:simplifiedMethod.maximumAnnualSupplies as=dollars-million} of supplies and
{ref tax/hst/on.json:simplifiedMethod.maximumAnnualPurchases as=dollars-million} of purchases last year; the supplies
before HST, wherever made, without financial services or sales of real property held as capital property, *Last year's
sales* with the associated businesses', the purchases including HST, *Last year's purchases*; empty takes this year's,
without the business's own sales of real property held as capital property, *Capital real property sales*, the part of
its real property sales that is) and when it ends during the year (this year's purchases including HST to date over the
purchase limit, or the sales of the quarters before the second or third over the supplies limit, the year's amounts
taken as even through it unless given by month; *Already using the simplified method* keeps it to the end of the first
quarter when last year's sales are over the limit, and doesn't test last year's purchases): its input tax credits are
the purchases including HST (capital purchases and meals too, but not real property, whose HST is claimed as usual)
times the rate's share of a price with it (13/113 in Ontario), the same as adding up each receipt when everything is
taxed at the full rate, with less bookkeeping. The result says when returns are due (with *Fiscal year starts*, each
return by its days, due a month after its period's last day, three after a fiscal year's, the same day number or the
month's last, and where that's a holiday the next day it may be filed on; its fiscal months taken as calendar months
from that day; *Returns elected*, a monthly, quarterly or annual period in effect from the year's start while the sales
allow it; see [When tax is paid](../planning/payments.md); how often is set by last year's sales before HST with the
associated businesses', as for the simplified method but only those made in Canada and without exports: *Last year's
sales in Canada* and *Associated businesses' sales in Canada*, empty when they're all of them): quarterly without an
election, monthly over {ref tax/hst/reporting.json:reportingPeriods[1].upTo as=dollars-million} (or from the quarter
whose earlier quarters' sales this year pass it), and annual a choice up to
{ref tax/hst/reporting.json:reportingPeriods[0].upTo as=dollars-million}, by election or kept from an annual period last
year, and whether an annual filer pays quarterly instalments (each on the day it's due, a month after its fiscal
quarter, ETA s. 237(1), and where that's a holiday the next day it may be paid on, Interpretation Act s. 26). Last
year's period carries over unless another is elected (*Last year's returns*; empty: none): an annual one while the sales
allow annual, a monthly one always. The annual period ends during the year when the sales made in Canada of the quarters
before the second or third pass that limit (this year's, by month or taken as even through it, with the associated
businesses' by month as given, else last year's taken as even): those quarters' instalments are on their own net tax,
annualized, or last year's (*Last year's net tax*), if less. *Days in last year* is for a year that wasn't 365 days (a
first or short one, or up to 53 weeks): last year's sales, revenue and net tax are taken as for a full year (× 365 over
its days), its purchases and the goods test's two figures as they were. Each method's figures are its GST34 return's
lines for the year, as CRA's RC4022 (and RC4058 for the quick method) fills them out: 101 sales and other revenue
(zero-rated sales in; for the quick method, its revenue with HST), 103 the HST collected (for the quick method, line 101
at its rate and the HST on its sales of real property and capital assets), 104 adjustments added, 106 input tax credits,
107 the quick method's credit, their totals 105 and 108, and 109 the net tax; line 101 to the dollar, as the return
rounds it. The rates are the province's where the business is (CRA RC4058). Meals and entertainment (and long-haul truck
drivers' meals) go apart from the other expenses: their input tax credits are claimed, and
{ref tax/hst/on.json:mealsAndEntertainmentRecaptureShare as=percent} of them
({ref tax/hst/on.json:longHaulTruckDriverMealsRecaptureShare as=percent} of the drivers') added back to net tax (ETA s.
236, GST34 line 104): given by month, in the return of the period that begins after the fiscal year, so this year's
first return adds last year's (empty: this year's, none after an annual period), or this year's where the year is one
annual period; given for the year alone, in the year's figures. The quick method claims none on them. The year's fiscal
months (twelve, each its sales and their parts, exports, basic grocery sales, purchases of each kind and the associated
businesses' sales, each adding up to the year's; each passenger vehicle then names the month its credit is claimed in)
give each reporting period its own return beside its due day: GST34 lines 101 to 109 on its own months, each rounded as
its return is, the quick method's {ref tax/hst/on.json:quickMethod.creditRate as=percent} credit period by period to the
year's first {ref tax/hst/on.json:quickMethod.creditOnFirst as=dollars}; the year's lines are their sums, and the tests
within the year read their quarters. Without months the year's lines are the year's own, a period's return is given only
where the year is one annual period, and the tests within the year take the year's amounts as even through it. The
associated businesses' sales by month (theirs in their fiscal months ending in each, before HST, wherever made, and the
part in Canada without exports, empty when it's all of them) go into the later quarters' tests; left out, last year's
are taken as even through the year.

Not covered: charities, public institutions and other bodies with rules of their own, what the HST law asks of a
registrant that a household's corporations never meet, and sales tax for provinces other than Ontario. Every sale is
taken at the province's rate and every purchase as wholly for the business.

Choices the law leaves open, the calculator's: amounts given for the year and not by month are taken as even through it;
last year's left empty are this year's; a quarter over the small supplier limit with no day given passes it on the day
its supplies, taken as even through its days, do; and the associated businesses are taken as associated throughout the
calendar quarters given.

*Small supplier, by calendar quarter* says whether the business is a small supplier, which needn't register for HST (ETA
s. 148), and from when it must be registered and charge HST: give the first calendar quarter (*First calendar quarter*
and its year) and each quarter's taxable supplies in a row: what became due or was paid in it for supplies made
anywhere, zero-rated ones in, without financial services, sales of capital property or the goodwill of a business sold,
before HST, with the associated businesses' in the same quarter (taken as associated throughout). Quarters before the
first had none, so a business already running gives the four before the ones it asks about. It stops being a small
supplier at the sale that takes a quarter over {ref tax/hst/reporting.json:smallSupplierLimit as=dollars} (*over the
limit on*, that sale's day; empty: the day the quarter's supplies, taken as even through its days, pass it), or at the
start of the second month of a quarter whose four quarters before are over it. From then it must be registered, applying
within 29 days of its first sale, and charges HST on every sale; a later quarter back under the limit doesn't end a
registration.

## Fields

- `HstRequest.sales`: The year's taxable sales made in the province at its rate (ETA s. 165), before HST: the supplies
  whose tax is GST34 line 103's, not the zero-rated sales below.
- `HstRequest.exports`: The year's exports (Part V of Schedule VI), zero-rated and not in sales; taxable supplies
  wherever made, in the threshold amounts where this year's stand in for last year's.
- `HstRequest.basicGrocerySales`: The year's sales of basic groceries (Part III of Schedule VI), zero-rated and not in
  sales; taxable supplies made in Canada, but not specified supplies for the quick method.
- `HstRequest.realPropertySales`: The part of sales that is the business's real property: the quick method remits its
  tax in full, and its total threshold amount leaves it out when this year's sales stand in for priorRevenue.
- `HstRequest.realPropertySalesToRegistrants`: The part of realPropertySales sold to a registrant, who self-assesses its
  tax (ETA s. 228(4)); the vendor collects none (s. 221(2)(b)).
- `HstRequest.capitalRealPropertySales`: The part of realPropertySales that is capital property (ITA s. 54), which the
  simplified method's and the reporting period's threshold amounts leave out.
- `HstRequest.capitalAssetSales`: The part of sales that is sales of its other capital assets (equipment, vehicles),
  remitted and left out as realPropertySales is.
- `HstRequest.businessType`: Whether the business provides services or mostly buys goods to resell, which sets its quick
  method rate; a goods business needs costOfPropertyForSale to be taken as one.
- `HstRequest.province`: The province the sales are made in, whose HST rate applies; left out, the default province.
- `HstRequest.taxableExpenses`: The operating expenses HST was paid on, before HST (rent, software, phone, supplies).
- `HstRequest.mealsAndEntertainment`: The year's food, beverages and entertainment, before HST and not in
  taxableExpenses: their credits are claimed and half added back (ETA s. 236(1)).
- `HstRequest.longHaulTruckDriverMeals`: Long-haul truck drivers' food and beverages during eligible travel, before HST
  and not in taxableExpenses: a fifth of their credits is added back.
- `HstRequest.capitalPurchases`: Capital personal property (computers, vehicles, equipment) before HST: input tax
  credits under every method, and in the simplified method's purchases.
- `HstRequest.realPropertyPurchases`: Real property (land, a building) bought, before HST: input tax credits under every
  method, but outside the simplified method's purchases.
- `HstRequest.PassengerVehicle.cost`: The vehicle's cost before HST; its credit is only on the capital cost limit for a
  vehicle acquired in its year (ITA s. 13(7)(g)).
- `HstRequest.PassengerVehicle.year`: The year the vehicle was acquired, whose capital cost limit it takes.
- `HstRequest.PassengerVehicle.fiscalMonth`: The fiscal month (1 to 12) whose return claims its credit; given with the
  request's months, else none.
- `HstRequest.costOfPropertyForSale`: For a goods-for-resale business: what it paid in the quick method's threshold
  period, with tax, for the goods it bought to sell or to make goods to sell, imports in, basic groceries and goods
  bought without tax out (Streamlined Accounting (GST/HST) Regulations s. 15(1), (2), (5)(a)). The period is last fiscal
  year for an election already in effect, else the four fiscal quarters the election relies on (s. 15(3)). Under a share
  of basicThresholdSupplies the services rate applies instead; left out, the business type is taken as declared.
- `HstRequest.associatedSupplies`: The associated businesses' taxable supplies in their last fiscal year, before HST,
  without financial services and sales of their real property that is capital property: the simplified method's
  threshold amount (Streamlined Accounting (GST/HST) Regulations s. 21.1(1)(b)). Each associate's over a year: an
  associate whose last fiscal year wasn't 365 days gives its supplies × 365 over that year's days, as do its parts below
  and associatedTax.
- `HstRequest.associatedCapitalAssetSales`: The part of associatedSupplies that is sales of their other capital assets,
  which the quick method's threshold amount leaves out and the simplified method's counts.
- `HstRequest.associatedRealPropertySales`: The part of associatedSupplies that is sales of their real property that
  isn't capital property, which the quick method's threshold amount leaves out.
- `HstRequest.associatedSuppliesInCanada`: The part of associatedSupplies made in Canada, without exports: the reporting
  period's threshold amount (ETA s. 249(1)(b)), each associate's × 365 over its own fiscal year's days where that
  wasn't 365. Left out, associatedSupplies.
- `HstRequest.associatedTax`: The HST that became collectible on associatedSupplies other than their capital asset and
  real property sales, for the quick method's limit. Left out, the province's rate on them.
- `HstRequest.priorSupplies`: Last fiscal year's taxable supplies, before HST, wherever made, without financial services
  and capital real property sales: the simplified method's threshold amount. Left out, this year's sales and exports.
- `HstRequest.priorSuppliesInCanada`: The part of priorSupplies made in Canada, without exports: the reporting period's
  threshold amount (ETA s. 249(1)(a)). Left out, priorSupplies.
- `HstRequest.priorRevenue`: The revenue including HST in the last four fiscal quarters before the year, the quick
  method's threshold period (Streamlined Accounting (GST/HST) Regulations s. 15(3)). Left out, this year's sales without
  real property and capital asset sales, with their HST, and its exports.
- `HstRequest.priorRevenueEarlier`: For a quick method election taking effect at the year's start, the revenue with HST
  in the four fiscal quarters ending a quarter before the year's last; the method is allowed when either period is
  within the limit (s. 15(3)(a)). Left out for an election already in effect.
- `HstRequest.basicThresholdSupplies`: Over costOfPropertyForSale's period, the business's own taxable supplies made in
  Canada (exports in) with their tax, without financial services, sales of its real property or capital assets and basic
  groceries (s. 2(2), 15(5)(a)). Required with costOfPropertyForSale.
- `HstRequest.priorPurchases`: Last fiscal year's taxable purchases, including HST: the simplified method's purchase
  threshold (s. 21.1(3)). Left out, this year's with the province's rate on them.
- `HstRequest.priorNetTax`: Last fiscal year's net tax (GST34 line 109): an annual filer's instalments are due only when
  it and this year's are both at the threshold or more (ETA s. 237(2), (3)). Left out, this year's.
- `HstRequest.priorYearDays`: The days in last fiscal year when they weren't 365 (up to 371, 53 weeks): last year's
  supplies, revenue and net tax are annualized, times 365 over them; its purchases and the goods test's two figures
  aren't. Left out, 365.
- `HstRequest.priorQuarterRevenue`: The revenue with HST of each of the five fiscal quarters before the year, oldest
  first, as priorRevenue counts it (Regulations s. 2(3)(a)): an election taking effect in the year takes the four ending
  in either of the last two quarters before its own (s. 15(3)(a)). A quarter not given had none.
- `HstRequest.priorQuickMethodRate`: The quick method rate of the reporting period just before the year (s. 15(6)), at
  which an election that ceases or is revoked in the first fiscal quarter remits there. Left out, this year's.
- `HstRequest.priorMealsAddition`: Last fiscal year's addition for food, beverages and entertainment credits (ETA s.
  236(1)), added in this year's first reporting period for a monthly or quarterly filer (s. 236(1.1)(c), GST34 line
  104). Left out, this year's addition, or none after an annual period (`priorPeriod` `ANNUAL`).
- `HstRequest.priorPeriod`: Last fiscal year's reporting period, which carries over without an election (ETA s. 245(2)).
  Left out, none carried: the period the threshold amount sets.
- `HstRequest.electedPeriod`: A reporting period elected to take effect by the year's first day (ETA s. 246 to 248): the
  year's periods while the threshold amount allows it. Left out, none.
- `HstRequest.fiscalYearStart`: The fiscal year's first day (ETA s. 123(1)), from which its reporting periods, returns
  and instalments are dated, its months taken as calendar months' spans. Left out, undated.
- `HstRequest.excludedBusiness`: Whether the business is one excluded from the quick method (legal, accounting,
  bookkeeping, financial or tax consulting).
- `HstRequest.quickMethodElected`: Whether the registrant elects the quick method for the year (Form GST74, ETA s. 227)
  where no dated election (`quickElectionDay` with a fiscal year) applies: elected, net tax is the quick method's where
  eligible; not, the regular method's. Left out, chosen by `policy.quickMethod`.
- `HstRequest.simplifiedMethodElected`: Whether the simplified method is in use at the year's start (an election under
  the Regulations' Part V.1): it then ends only as s. 21.2(2) says.
- `HstRequest.policy`: How each election left out is chosen (`HstPolicy` below); the response's `elections` say how each
  was.
- `HstPolicy.quickMethod`: How the quick method's election (Form GST74) is chosen where it and its day are left out:
  `LEAST_TAX` (the default), elected where the quick method is allowed and its net tax (line 109) is less than the
  regular method's.
- `HstRequest.quickElectionDay`: The day the quick method's election (Form GST74) took or takes effect, the first day of
  a reporting period (Regulations s. 16(1); ETA s. 227(2)). Left out, none; the quick method is worked as an election
  taking effect on the year's first day would be.
- `HstRequest.quickRevocationDay`: The day a revocation of the election takes effect (ETA s. 227(3)(b)), at least a year
  after the election: the quick method covers the periods before it. Left out, none.
- `HstRequest.Month.sales`: The month's taxable sales before HST, a part of the year's sales.
- `HstRequest.Month.exports`: The month's zero-rated exports, a part of the year's exports.
- `HstRequest.Month.basicGrocerySales`: The month's zero-rated sales of basic groceries, a part of the year's.
- `HstRequest.Month.realPropertySales`: The part of the month's sales that is realPropertySales.
- `HstRequest.Month.realPropertySalesToRegistrants`: The part of the month's realPropertySales that is
  realPropertySalesToRegistrants.
- `HstRequest.Month.capitalRealPropertySales`: The part of the month's realPropertySales that is
  capitalRealPropertySales.
- `HstRequest.Month.capitalAssetSales`: The part of the month's sales that is capitalAssetSales.
- `HstRequest.Month.taxableExpenses`: The month's taxableExpenses before HST.
- `HstRequest.Month.mealsAndEntertainment`: The month's mealsAndEntertainment before HST.
- `HstRequest.Month.longHaulTruckDriverMeals`: The month's longHaulTruckDriverMeals before HST.
- `HstRequest.Month.capitalPurchases`: The month's capitalPurchases before HST.
- `HstRequest.Month.realPropertyPurchases`: The month's realPropertyPurchases before HST.
- `HstRequest.Month.associatedSupplies`: The associated businesses' taxable supplies before HST in their fiscal months
  ending in this one, as associatedSupplies counts them: the later quarters' threshold amounts. Given for every month or
  none; none, last year's spread evenly.
- `HstRequest.Month.associatedSuppliesInCanada`: The part of the month's associatedSupplies made in Canada, without
  exports (ETA s. 249(2)(b)). Left out, associatedSupplies.
- `HstRequest.ThresholdPeriod.days`: The threshold period's days (C): the total threshold amount takes the revenue times
  365 over them. Left out, 365.
- `HstRequest.CalendarQuarter.overThresholdOn`: In a quarter whose taxable supplies, with the associates', passed the
  small supplier limit: the day of the supply that took them over it, from which it isn't a small supplier (s. 148(2)).
  Left out, the day they pass it spread evenly through the quarter's days.
