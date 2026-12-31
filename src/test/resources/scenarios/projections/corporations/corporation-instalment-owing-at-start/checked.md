Checked by hand when added (2026-11-23), worked from the law before the engine ran.

OpCo, Alex's (Sam's spouse), holds $10,000 at the plan's start, 2029-01-01, earns nothing and pays no one. Its 2028
return: federal tax $27,000 and Ontario's $9,000, paid by monthly instalments of $3,000 (ITA s. 157(1)(a)), with a
$1,000 balance (s. 157(1)(b), the opening's `taxOwing`) after all of them. December's instalment, due on the last day of
the month, December 31, 2028, a Sunday, is payable on January 2, 2029 (Interpretation Act s. 26: the next day that is
not a holiday, New Year's Day being one, s. 35(1) "holiday"), and isn't paid at the start: its statement of account
shows it owing (`unpaidInstalments`, $3,000 due 2029-01-02).

- 2029: OpCo pays the $3,000 instalment on January 2 and the $1,000 balance on its 2028 balance-due day, February 28,
  2029 (s. 248(1) "balance-due day" (d)(ii): no small business deduction claimed, so the end of the second month after
  the year), both 2028's tax, no expense of 2029. Its cash at 2029's end: $10,000 − $3,000 − $1,000 = $6,000; its net
  assets at the start are its cash less what it owes, $10,000 − $1,000 − $3,000 = $6,000, as at the end.
- Its 2029 taxable income and tax are nil, so it pays no 2029 instalments: s. 157(2.1)(a), the year's taxes $3,000 or
  less, though its first instalment base is 2028's $36,000. Nothing owing at 2029's end.

The engine agreed: 2029's `lastYearTaxInstalments` $3,000 and `taxPaid` $4,000 (the instalment and 2028's balance,
`payments.lastYearBalance` $1,000 due 2029-02-28), cash and net assets $6,000, `instalmentsDue` false, nothing owing.
