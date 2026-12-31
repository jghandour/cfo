Checked by hand (2026-10-29), a spousal plan's withdrawal taxed to the contributor counting in the annuitant's J for the
RRSP over-contribution tax. Alex (56) and Sam (54), retired, no income. Sam contributes $12,000 from savings to their
own RRSP on February 1, 2026, with no room; on July 1 a $10,000 expense is paid from Sam's $12,500 spousal RRSP, which
Alex contributed $10,000 to in 2025 (attribution allowed). Both die December 31, 2027. No returns or inflation, so 2027
reads 2026's tables. The expected figures were worked out before the engine was run; every one agreed.

The law (ITA, read at Justice Laws): s. 146(8) includes in Sam's income all Sam receives out of an RRSP; s. 146(8.3)
includes in Alex's the lesser of Alex's spousal premiums in the year and the two before and that amount, and s.
146(8.6)(b) lets Sam deduct what (8.3) put in Alex's income. J in s. 204.2(1.2) is what the individual received out of
an RRSP "and included in computing the individual's income", less only a s. 60(l) deduction (J(b)): the (8.6)(b)
deduction leaves the inclusion under (8) in place, so the whole withdrawal is in Sam's J. (CRA's example has the
annuitant report nothing of the attributed part on line 12900, the inclusion and the deduction netted, as the
projection's returns do.)

- 2026, the withdrawal: $10,000 net is $12,500 gross with 20% withheld (a lump sum over $5,000 to $15,000, Reg. 103(4)),
  $2,500; the spousal plan is empty. Alex's income: the lesser of $10,000 and $12,500, $10,000 (the SPOUSAL_ATTRIBUTION
  warning); Sam's $12,500 less the $10,000 deduction: $2,500. Both under the basic personal amounts (federal $16,452,
  Ontario $12,989) and the health premium's $20,000 (tax/personal/2026/federal.json and on.json): no tax, and the $2,500
  withheld comes back on April 30, 2027.
- 2026, Sam's over-contribution tax (s. 204.1(2.1)): the undeducted premiums (H nil + I $12,000 − J) past the deduction
  limit (nil) and the $2,000 buffer (s. 204.2(1.1); Sam turned 18 long before). February to June, $12,000 − $2,000 =
  $10,000 over, 1% a month: $500. From July J is $12,500: $12,000 − $12,500 is below nil, so no excess. $500, paid from
  chequing on December 31 (were J to leave the attributed $10,000 out, it would be $2,500, and July to December $12,000
  − $2,500 − $2,000 = $7,500 over: $450 more). Chequing $100,000 − $500 = $99,500.
- 2027: H is nil (the year-end −$500 "if any"), no contributions: no excess. The Groceries and Essentials Benefit on
  2026's family net income of $12,500 (s. 122.5; benefits/credit/2026/federal.json): $445 for each spouse, July and
  October's quarters: $890 ÷ 4 × 2 = $445; Ontario's sales tax credit (Taxation Act, 2007 (Ontario) s. 103.8(3);
  benefits/credit/2026/on.json), $378 for each, under the family threshold: $756 a year, July to December $378; $823 in
  all.
- December 31, 2027, both die: Sam's RRSP, $12,000, is income on Sam's final return (s. 146(8.8); no surviving spouse to
  roll it to), under the basic personal amount: no tax. Chequing $99,500 + $2,500 + $823 + $12,000 = $114,823.
- Probate: Alex's estate, chequing before the RRSP passes, $102,823: 53 × $15 = $795 (Estate Administration Tax Act,
  1998 s. 2(6.1); tax/estate/on.json); Sam's RRSP names a beneficiary, outside the estate. After-tax estate $114,823 −
  $795 = $114,028.
