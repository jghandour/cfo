---
title: "When tax, HST and payroll are paid"
order: 23
---

From CRA's rules, for each corporation's taxation year (`taxYearEnd`, defaulting to December 31) and a perfect
compliance history. The plan pays each on its date, and the Corporate tax, HST and Payroll calculators show the
schedule.

### Corporate tax

Monthly instalments on the last day of each month, or quarterly for a small CCPC (it claims the small business deduction
this year or last, and its group's taxable income this year or last is at most
{ref tax/corporate/payments/federal.json:instalments.quarterly.taxableIncomeLimit as=dollars} and its taxable capital
this year or last at most
{ref tax/corporate/payments/federal.json:instalments.quarterly.taxableCapitalLimit as=dollars-M}). Instalments are last
year's tax spread evenly: federal Part I (T2 line 700), each instalment less as much of the year's own dividend refund
(line 784), plus the province's (line 760; Ontario's from its Schedule 5, line 290), each needed only when both last
year's and the year's own are over its Act's threshold (federal
{ref tax/corporate/payments/federal.json:instalments.threshold as=dollars}, Ontario's
{ref tax/corporate/payments/on.json:instalments.threshold as=dollars}). Part IV and the balance are due two months after
the year end, or three for a small CCPC within its limit. Last year's balance (Tax owing at start) is due on last year's
balance-due day, the corporation's Tax owing due (its last T2's); empty, the plan takes it by this year's conditions, a
year earlier. Instalments due before the plan starts are taken as paid; a balance still owing at the start after its due
day is paid then; what's owing at a year end is kept in cash and comes off its net assets. A December 31 instalment
payable in January (December 31 a Sunday, then New Year's Day: Interpretation Act s. 26) is paid then, in the next year,
and owing at the year end; one of last year's still to pay at the plan's start goes under the corporation's Last year's
instalments owing at start.

### HST

Quarterly returns up to {ref tax/hst/reporting.json:reportingPeriods[1].upTo as=dollars-M} of last year's taxable
supplies made in Canada (with associated businesses), monthly above; you may elect monthly, or annual up to
{ref tax/hst/reporting.json:reportingPeriods[0].upTo as=dollars-M} (CRA gives most small businesses annual when they
register, and an annual period carries on while it's allowed). Due a month after a monthly or quarterly period, three
months after an annual one; annual filers whose net tax this year and last are both
{ref tax/hst/reporting.json:annualFilerInstalments.threshold as=dollars} or more pay quarterly instalments, each a
quarter of the lesser.

### Payroll

The tax, CPP and EI withheld, and the employer's CPP and EI, are remitted on the 15th of the next month (a regular
remitter; quarterly where it opts in and may; the other schedules are under [Payroll](../payroll/payroll.md)). Ontario's
Employer Health Tax: a rate from {ref payroll/payroll-tax/on.json:rates[0].rate as=percent} to
{ref payroll/payroll-tax/on.json:rates[8].rate as=percent} by the year's total pay, on pay above the exemption
({ref payroll/payroll-tax/on.json:exemption as=dollars}, indexed for each five years from 2029, shared within the
associated group, largest payroll first; none over {ref payroll/payroll-tax/on.json:exemptionPayrollLimit as=dollars}),
paid monthly once the year's pay passes {ref payroll/payroll-tax/on.json:instalmentThreshold as=dollars}, else by March
15 of the next year.
