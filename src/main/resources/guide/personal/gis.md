---
title: "GIS"
order: 4
operations:
  - personal-benefit-oas-gis
  - personal-benefit-oas-gis-years
---

The GIS calculator (the `personal-benefit-oas-gis` tool and `/api/v1/personal/benefit/oas/gis`; no standalone page in
the web app) works out the Guaranteed Income Supplement for a person on OAS, with the Allowance of a spouse aged 60 to
64 and the province's income supplement top-up, or the Allowance for the Survivor of a widow or widower aged 60 to 64:
month asked and each month of its year, at its quarter's amounts. None of them is taxable: the year's amount is income
on the return and deducted again.

Not covered: another province's top-up, any social security agreement other than the Canada-US one, separation and
incarceration, self-employment income in a statement of estimated income, and a month before the first quarter whose
amounts this has (the error names it).

### Year and month

The month asked (January when left empty); the year's other months are worked out too, each at its quarter's amounts. A
benefit year runs July to June on the income of the calendar year before it, so January to June are on the year before
last's income and July to December on last year's.

### Who and spouse

A pensioner gets the GIS; a survivor aged 60 to 64 without a spouse gets the Allowance for the Survivor instead. A
pensioner's spouse receiving OAS, one who doesn't, or one aged 60 to 64 who qualifies for the Allowance (ten years in
Canada after 18) each have their own rates; a spouse who qualifies but whose couple's income gives no Allowance counts
as one who doesn't receive OAS.

### Net income

The base year's net income without OAS, the GIS, the Allowance or a CPP death benefit, less three times any unused
dividend tax credit and the CPP and EI on pay. *Of which employment* is the part from a job or a business: its first
{ref oas/{year}.json:gis.employmentExemption as=dollars} and half the next
{ref oas/{year}.json:gis.employmentPartialExemption as=dollars} don't count. A couple's incomes are added together.

### Years in Canada and your OAS

The years after 18 your OAS counts (a survivor's own): with fewer than 40 your OAS is partial and the GIS adds what it
doesn't pay; under 10 (only under a social security agreement) every amount is that many tenths. *Your OAS a month* is
your pension without a deferral's increase (the law leaves it out, so deferring doesn't lower the GIS). *Full OAS a
month* is the full pension with the increase from 75; the province's top-up reads it with a spouse who doesn't receive
OAS.

### Your spouse

*Spouse's years in Canada*: a spouse on the Allowance with fewer than 10 years after 18 (only under an agreement) gets
that many tenths of it. *Spouse's OAS starts*: for a spouse without OAS yet, its first month; from it the couple's rates
apply, and in the months before it in the same July-June year but an earlier quarter the GIS adds no top-up. *Spouse
paid OAS or the Allowance another month*: a spouse paid either in another month of the July-June year (the Allowance
before an absence, or from turning 60) leaves the GIS no top-up in a month they have neither: the Act defines the top-up
only for a pensioner whose spouse can be paid nothing that year. *Spouse doesn't get the province's top-up*: a spouse on
OAS without it (a provincial income supplement may require a GIS and provincial residence); the statute then gives no
amount for you.

### Other half

The incomes of the other benefit year the calendar year spans, for the year's months in it; left empty, the same
incomes.

### Estimated income

A statement of estimated income, yours or your spouse's, after you stop working, close a business or a pension stops or
drops: from its month the GIS uses the estimate instead of the base year's income, for the July-June year of the month
shown. The event is in that July-June year (from the month after you stop, or from the pension's month) or in the 18
months before it (from July). *In the month of* is the month of your last day paid or worked, or of the pension's
change. *Pension income* (CPP but its death benefit, employer pensions, annuities, EI, support, disability insurance and
workers' compensation; not OAS) is what you receive in the year estimated: after the month you stop, or from the
pension's month, and the whole year when the event was in December of the year before or in the base year; it is
annualized where the law says. *Other work income* is the year's employment income from work that didn't stop (after a
pension's loss, all of it), before deductions, as on line 10100 of its return; *Its EI premiums* and *Its base CPP
contributions* and *Its enhanced CPP contributions* are the employee's on that pay (lines 31200, 30800 and 22215), which
the GIS takes off it; *Base year without work or pensions* is the base year's income as *Net income* above counts it (no
OAS, GIS or Allowance, the unused dividend tax credit taken), leaving out work and pension income. The estimate is the
three together. Filing one is your choice: file it where it pays more.

### Paid on another income

When the base year's income is known only after the GIS was paid on it (a reassessment's notice of the year's return),
what was paid is adjusted. Each *Paid on another income* month is one of the shown month's July-June year paid before,
up to its twelve, with what it paid from your payment statements; *Net income it was paid on* (and your spouse's) is the
income first shown. Where your own income turns out higher, what was paid over what it now gives is withheld from later
payments; where lower, the difference is paid. What only your spouse's income changes is withheld where you were paid
more than it gives, and nothing more is paid where you were paid less: only your own income's change is paid. The
province's top-up is adjusted the same way by its own statute (Ontario's pays no difference under
{source "provincial income supplement statute": $5}).

### Still to be recovered

What an earlier overpayment leaves to be withheld (the last result's *Still to be recovered*, or a notice's): this
year's payments are withheld in full until it is, the GIS or the Allowance first, then your OAS. The province's comes
out of its top-up only, each overpayment its own row of *The province's still to be recovered* with the month it must
begin by (Ontario's: the end of the July-June year after the one overpaid), the oldest first and a later one out of what
is left of the month's top-up; once begun, it goes on where the province's Act allows.

### Inflation

Indexes the quarters after the latest published one, as the Consumer Price Index's stand-in, and the province's top-up
past the months its own price index is published.

How it's shown, where the law leaves it open: the recovery tax on OAS past the pension is one figure for the GIS and the
Allowance together (the tax is on their total); where the GIS is Part II's less your spouse's Allowance, the Allowance
comes off the GIS's base first, then its top-up; an Allowance of
{ref oas/{year}.json:gis.minimumAllowanceMonthly as=dollars} or less is paid
{ref oas/{year}.json:gis.minimumAllowanceMonthly as=dollars}, shown on its base; each amount is to the cent. Your
pensions are this month's, used for every month of the year, and the spouse's situation is this month's for every month
unless their OAS starts later; a statement of estimated income is for the shown month's July-June year, the year's other
months keeping their base year's income.

## Fields

- `GisRequest.year`: the calendar year asked about; the current year when empty.
- `GisRequest.month`: the month the result is shown for; January when empty. The year's other months are worked out too.
- `GisRequest.applicant`: a pensioner, for the GIS (and their spouse's Allowance), or a survivor aged 60 to 64, for the
  Allowance for the Survivor (OAS Act s. 21).
- `GisRequest.spouse`: the applicant's spouse: none, receiving the OAS pension, without it, or aged 60 to 64 and
  qualified for the Allowance; each has its own rate.
- `GisRequest.province`: where the pensioner lives, the province whose top-up to the GIS is paid with it, where it has
  one.
- `GisRequest.income`: the base year's income for the GIS, as OAS Act s. 2 counts it with deductions (a)(ii), (iii) and
  (d) taken and the employment exemption (b.1) not; or, in its place, the base year's return.
- `GisRequest.oasPension`: the pensioner's own OAS pension for the month without a deferral's increase, the 75+ increase
  included (s. 12(5)'s B); the residence share of the full pension when empty.
- `GisRequest.fullOasPension`: the full monthly pension for the pensioner, the 75+ increase included (s. 12(5), A(b); s.
  7(5)), which the province's top-up may read too; the maximum when empty.
- `GisRequest.residencyYears`: the applicant's years of residence in Canada after 18 as of the month before; under ten
  (only under an agreement), each amount is that many tenths. Forty when empty.
- `GisRequest.spouseResidencyYears`: a spouse on the Allowance's years of residence in Canada after 18; under ten (only
  under an agreement), the special qualifying factor multiplies the Allowance (s. 22(3), 22.1(2)). Ten or more when
  empty.
- `GisRequest.spousePensionFrom`: the first month for which a pension may be paid to a spouse who has none in the month
  (s. 12(1)(b)(ii)); from it the spouse is a pensioner. Empty: none in the year.
- `GisRequest.spouseBenefitInPeriod`: whether a spouse without a pension in the month may be paid a benefit for another
  month of the payment period, so that no top-up is added (s. 12.1(1) C).
- `GisRequest.spouseReceivesProvincialSupplement`: whether a spouse receiving the OAS pension is entitled to the
  province's top-up in the month, which its Act may ask of a couple.
- `GisRequest.inflationRate`: the yearly growth of the amounts and thresholds for years past the published tables; nil
  when empty.
- `GisRequest.BaseYearReturn.netIncomeWithoutEmploymentBusinessOrPension`: net income on the return as though the year
  had no income from an office, employment or business and no pension income (s. 14(2)(c)); asked where a statement of
  estimated income takes its base-year part from the return.
- `GisRequest.BaseYearReturn.cppDeathBenefit`: the CPP death benefit in other income (line 13000), left out of the
  income (s. 2 "income" (c)(ii)); nil when empty.
- `GisRequest.BaseYearReturn.unusedDividendTaxCredit`: the federal dividend tax credit past the tax otherwise payable
  (Schedule 1), its multiple left out ((d)); nil when empty.
- `GisRequest.BaseYearReturn.unusedDividendTaxCreditWithoutEmploymentBusinessOrPension`: the same on the return as
  though the year had no income from an office, employment or business and no pension income (s. 14(2)(c)); nil when
  empty.
- `GisRequest.BaseYearReturn.selfEmploymentIncome`: net self-employment income (T1 line 27, OAS Act s. 2 "income" (b),
  (b.1)), signed; nil when empty.
- `GisRequest.BaseYearReturn.selfEmployedCppContributions`: CPP contributions payable on self-employment income (T1 line
  42100, OAS Act s. 2 "income" (b)(i)); nil when empty.
- `GisRequest.EstimatedIncome.otherBusinessIncome`: net self-employment income for the estimated year from any business
  other than one that ceased (s. 14(2)(b)), signed; nil when empty.
- `GisRequest.EstimatedIncome.otherBusinessCppContributions`: CPP contributions on `otherBusinessIncome` (s. 2 "income"
  (b)(i)); nil when empty.
- `GisRequest.EstimatedIncome.otherBaseYearIncome`: the base year's income as though it had no income from an office,
  employment or business and no pension income (s. 14(2)(c)). Empty with the person's base year return: worked out from
  it.
- `GisRequest.PaidMonth.month`: a month the earlier determination paid.
- `GisRequest.PaidMonth.supplement`: the applicant's supplement paid for it, base and top-up.
- `GisRequest.PaidMonth.allowance`: the applicant's own Allowance or Allowance for the Survivor paid for it.
- `GisRequest.PaidMonth.provincialSupplement`: the province's top-up paid for it, by the province's own Act.
- `GisRequest.Recovering.federal`: what is still to be withheld by the federal Act out of any later benefit (s. 18(a),
  37(2.1)); nil when empty.
- `GisRequest.ProvincialRecovery.amount`: the province's recovery still to be withheld out of its top-up, by the
  province's own Act.
- `GisRequest.ProvincialRecovery.deductionBy`: the last month the deduction may begin with.
- `GisRequest.ProvincialRecovery.begun`: whether something of it has been withheld.
- `GisRequest.DeceasedSpouse.oasPensionFrom`: the late spouse's OAS pension's first month, where they were a pensioner:
  the survivor was then their spouse entitled to the Allowance (s. 19(1)). Empty: not a pensioner, or not known.
- `GisRequest.PersonalInformation.dateOfDeath`: the person's death; no benefit for a month that begins after it.
- `GisRequest.PersonalInformation.allowanceApplicationReceived`: the day an application for an Allowance was received
  (Regulations s. 12); its approval is effective the day they became entitled, but not before a year before it. Empty,
  with allowanceApproved empty: made as soon as they were entitled.
- `GisRequest.PersonalInformation.allowanceApproved`: the month an application for an Allowance was approved, as its
  approval is effective; payment starts the month after (Act s. 23(1)). Empty: worked out from
  allowanceApplicationReceived.
- `GisRequest.PersonalInformation.residencyYears`: the years of residence in Canada after 18 at 65, as the OAS pension
  counts them; the Allowance's ten years (s. 19(1), 21(1)) are counted back from them. Forty when empty.
- `GisRequest.PersonalInformation.residencyMonths`: the months of residence past those years; 0 when empty.
- `OntarioEstimatedIncome.employmentIncome`: the estimated year's income from an office, employment or business as OAS
  Act s. 2 counts it, with the employee's EI premiums and CPP contributions off.
- `OntarioEstimatedIncome.otherIncome`: the estimated year's other income as s. 2 counts it, none from an office,
  employment or business and no defined income; less than nil where the deductions are more than it.
