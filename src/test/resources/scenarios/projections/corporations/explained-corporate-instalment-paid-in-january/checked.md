Checked by hand when added (2026-11-20), from the request and the projection's rule before the engine ran: a calendar
year's run holds only its own days, so an instalment whose payment day runs into January is paid in the next year's run,
owed at the year end as the balance is (docs/model/projection.md, Flows).

The plan: HoldCo, Alex's, holds $1,000,000 of investments (a summary, no return, a cost base of $200,000) and a nil
chequing account, realizes $100,000 of gains on purpose each December 31, and pays monthly instalments on last year's
tax (the opening's 2027 federal $24,000 and Ontario $6,000). Alex dies on December 31, 2029 (born 1978, life expectancy
51), so the plan is 2028 and 2029; no inflation, no household income.

2028's instalments (ITA s. 157(1)(a)(ii): on or before the last day of each month, 1/12 of the first instalment base,
Reg. 5301(1), 2027's tax × 365 / 365): $24,000 / 12 + $6,000 / 12 = $2,500 each, no dividend refund to take off (s.
157(3)). The year's own tax is over $3,000 federal and provincial (below), so s. 157(2.1) doesn't excuse them. Each is
paid on its last day of the month, or the next day that isn't a holiday where it is one (Interpretation Act s. 26;
`holidays/federal.json`: Sundays and s. 35(1)'s days): April 30 (a Sunday) on May 1, September 30 (a Saturday, the
National Day for Truth and Reconciliation, then a Sunday) on October 2, and December 31 (a Sunday, then New Year's Day)
on January 2, 2029. So 2028's run pays eleven, $27,500 (`taxInstalments`), and the twelfth, $2,500, is owed at the year
end (`taxInstalmentsOwing`), paid in 2029's run on January 2 (2029's `lastYearTaxInstalments`).

The chequing account holds nothing, so each instalment is paid by selling $2,500 of the investments the same day. The
cost base is a fifth of the value, and a sale takes the cost base by its share of the value (the cost to the cent), so
each of 2028's eleven sales costs $500 and gains $2,000, the ratio unchanged after each: $27,500 sold (`sales`), $22,000
gained (`realizedGain`). On December 31 $100,000 is realized on purpose (`harvestedGain`), the cost base rising by it.
At 2028's end the investments are $1,000,000 − $27,500 = $972,500 at a cost of $200,000 − $5,500 + $100,000 = $294,500.

2028's T2 (s. 38, s. 39(1): the gains for the year are from dispositions in it): Schedule 6 $122,000 (line 890), taxable
$61,000, all aggregate investment income. Federal: 38% $23,180 (s. 123), less the 10% abatement $6,100 (s. 124, all
earned in Ontario), no general rate reduction (s. 123.4: a CCPC's full-rate taxable income leaves out its aggregate
investment income), plus the refundable 10⅔% $6,507 (s. 123.3, $6,506.67 at the line's dollar): $23,587. Ontario 11.5%:
$7,015. Net tax $30,602, no dividend refund (no dividends paid). Its balance (s. 157(1)(b)): $30,602 − the year's twelve
instalments $30,000 = $602 (`taxOwing`), due two months after the year end (s. 248(1) "balance-due day" (d)(ii): no
small business deduction), February 28, 2029, a Wednesday. HoldCo's net assets at 2028's end: cash nil + investments
$972,500 − $602 − $2,500 = $969,398.

2029's run opens with the January 2 instalment: $2,500 sold that day at a cost of $294,500 × $2,500 / $972,500 =
$757.0694, $757.07 to the cent, a gain of $1,742.93, dated January 2, 2029: in 2029's book (its `realizedGain` and the
trace's RealizedGain) and on 2029's Schedule 6, not 2028's.

Regression only, not worked by hand: the rest of 2029 (its instalments on 2028's tax × 365 / 366, the leap year's days,
Reg. 5301(1); the balance's sale; the year's T2), Alex's death and the shares' tax, the estate, and every RDTOH, CDA and
GRIP figure.

2026-11-23, Schedule 6 at the form's precision (the corporate tax design's A1, in the history; s. 38(a), the form's line
890 in dollars and R its half in dollars): only the regression part moved, the shares at Alex's death, valued on
HoldCo's tax with its gain written in dollars before its half, $922,000 to $921,999, the shares' tax $212,740.05 to
$212,739.56 and the estate with them; no worked figure moved.
