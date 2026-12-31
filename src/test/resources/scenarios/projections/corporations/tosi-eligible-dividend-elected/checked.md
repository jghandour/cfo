Checked by hand when added (2026-11-12), worked from the law before the engine ran, against ITA s. 89(1) "general rate
income pool" and "excessive eligible dividend designation" (a), s. 185.1(2), s. 120.4(1) "split income" (a)(i) and (2),
ss. 82(1)(b) and 121 and the Taxation Act, 2007 (Ontario) ss. 12.1(2) and 19.1 (src/test/resources/law; the rates as
`tax/personal/2026/` has them).

corporate-tosi-investment-business with Sam's dividend a single $50,000 eligible one on December 31, 2026, OpCo opening
2026 with a $20,000 GRIP (`opening.notional.grip`) and $60,000 of cash. Sam has no exclusion, as there, so the dividend
is split income.

- OpCo's GRIP at the end of 2026 is $20,000: no income taxed at the general rate (it earns nothing), no eligible
  dividend in 2025 (E). A = $50,000, so the excessive designation is $30,000 (s. 89(1), (a)), 0.6 of the dividend. OpCo
  elects it a separate taxable dividend (s. 185.1(2); Sam concurs, (3)): Sam receives $20,000 eligible and $30,000
  non-eligible, and no Part III.1 is payable.
- Both parts are taxable dividends from a private corporation, so split income (s. 120.4(1) (a)(i)), each at its own
  gross-up and credit: eligible $20,000 × 1.38 = $27,600, non-eligible $30,000 × 1.15 = $34,500, $62,100 in all (T1206).
- Federal: 33% × $62,100 = $20,493.00, less the credits 6/11 × $7,600 = $4,145.45 and 9/13 × $4,500 = $3,115.38 (s.
  121): $13,232.17.
- Ontario: 20.53% × $62,100 = $12,749.13 (s. 12.1(2), the top rate with the surtax in it), less the credits 36.3158% ×
  $7,600 = $2,760.00 and 22.895% × $4,500 = $1,030.28 (s. 19.1 (b), (a.3)): $8,958.85.
- Sam's split income tax $22,191.02 (exactly 22,191.015, half up), his ordinary tax nil (line 23200 deducts the split
  income).

The engine gives these figures to the cent: OpCo's dividends to people $20,000 eligible and $30,000 non-eligible, the
election's warning and the TOSI one, Sam's split income $62,100, its tax $22,191.02.

Before the fix the engine would have taken the whole $50,000 as eligible split income ($69,000 grossed up, the T1
showing the $20,000 and $30,000): $12,406.36 federal and $7,265.70 Ontario, $19,672.06.

Alex and Sam's estates (their deaths on December 31, 2028) aren't worked here.

Re-checked 2026-11-12: Schedule 55 shows the election as the form has it, line 150 all the eligible dividends designated
(the parts elected under s. 185.1(2) among them) and line 180 the elected parts, so the excessive designation shows and
is all elected; Part III.1 stays nil and nothing else moves.
