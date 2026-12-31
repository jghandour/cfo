Checked by hand when added (2026-11-12), worked from the law before the engine ran, against ITA ss. 83(2), 184(2), (3),
89(1) "capital dividend account", 120.4(1) "split income" (a)(i) and (2), ss. 82(1)(b) and 121 and the Taxation Act,
2007 (Ontario) ss. 12.1(2) and 19.1 (src/test/resources/law; the rates as `tax/personal/2026/` has them).

tosi-eligible-dividend-elected with Sam's dividend a $30,000 capital dividend on December 31, 2026, OpCo opening 2026
with a $10,000 capital dividend account (`opening.notional.cda`) and no GRIP. Sam has no exclusion, as there.

- The capital dividend is past the CDA by $20,000 (s. 184(2)); OpCo elects (s. 184(3)) rather than pay Part III tax:
  $10,000 stays a capital dividend, and the $20,000 excess is a separate taxable dividend (s. 184(3)(c)), non-eligible
  (no designation), which Sam, the class's only holder, is deemed to receive (s. 184(3)(d)).
- That $20,000 is a taxable dividend from a private corporation, so split income (s. 120.4(1) (a)(i)); the $10,000
  capital dividend isn't income. $20,000 × 1.15 = $23,000 on T1206.
- Federal: 33% × $23,000 = $7,590.00, less 9/13 × $3,000 = $2,076.92 (s. 121): $5,513.08.
- Ontario: 20.53% × $23,000 = $4,721.90, less 22.895% × $3,000 = $686.85 (s. 19.1 (a.3)): $4,035.05.
- Sam's split income tax $9,548.13, his ordinary tax nil (line 23200 deducts the split income); the TOSI warning for
  $20,000.

The engine gives these figures to the cent: OpCo's dividends to Sam $10,000 capital and $20,000 non-eligible, the
election's warning (CAPITAL_DIVIDENDS_ELECTED_TAXABLE) and the TOSI one, each for $20,000, split income $23,000, its tax
$9,548.13.

2026-11-12, the Ontario Health Premium, read after the run (the check above had left it out): the premium's base is the
combined income, taxable income plus the split income where s. 12.1 applies (Taxation Act, 2007 s. 24(0.1), X + Y), so
line 23200's deduction doesn't take the split income out of it. $0 + $23,000 = $23,000, over $20,000 by $3,000: 6% ×
$3,000 = $180 (s. 24(2) para. 2). Sam's total tax $9,548.13 + $180 = $9,728.13, as the engine has it.

Before this fix the engine left a capital dividend's income out of TOSI altogether, so the $20,000 was taxed on Sam's T1
at the ordinary rates and no TOSI warning was given.

Alex and Sam's estates (their deaths on December 31, 2028) aren't worked here.
