Checked by hand (2026-10-29), what December 31 does in order: Alex, 60, single, retired, has $600,000 of bonds paying 5%
(reinvested), a fund worth $20,000 that cost $120,000, a $20,000 RRSP, a $30,000 TFSA $10,000 over the room, and $50,000
in chequing; 2025's net tax owing was $4,000. An income target fills his 2026 taxable income to $40,000 from the RRSP;
he dies December 31, 2027. No inflation, so 2027 reads 2026's tables. The expected figures were worked out before the
engine was run; every one agreed.

- 2026's instalments: 2025's net tax owing passed $3,000 (s. 156.1(1)), so a quarter of it, $1,000, on each of March,
  June, September and December 15 (s. 156(1)(a)(ii)); 2026's own net tax owing, $3,110.78 below, passes $3,000 too.
- December 31, 2026, in order. The TFSA's over-contribution tax: 1% of the $10,000 excess each month (s. 207.02),
  $1,200, from chequing. The fill: the bonds' $30,000 of interest (s. 12(1)(c)) leaves $10,000 to $40,000, drawn from
  the RRSP, 20% withheld (a lump sum over $5,000 to $15,000, Reg. 103(4)): $2,000, so $8,000 into chequing. The year's
  tax on $40,000 (tax/personal/2026/federal.json and on.json): federal 14% × $40,000 = $5,600 − 14% × $16,452 =
  $2,303.28 (s. 117(2), 118(1)B(c)): $3,296.72; Ontario 5.05% × $40,000 = $2,020 − 5.05% × $12,989 = $655.94: $1,364.06,
  past the tax reduction's 2 × $300; the health premium at $40,000, $450. Total $5,110.78, against $2,000 withheld and
  $4,000 of instalments: $889.22 back on April 30, 2027. Its net tax owing (line 43500 less line 43700) is $3,110.78.
  Chequing: $50,000 − $4,000 − $1,200 + $8,000 = $52,800.
- 2027: the $889.22 refund; the Groceries and Essentials Benefit for July and October on 2026's $40,000 (under the
  $46,432 where it starts to fall, s. 122.5; benefits/credit/2026/federal.json): ($445 + $234) ÷ 4 × 2 = $339.50;
  Ontario's sales tax credit (Taxation Act, 2007 (Ontario) s. 103.8(3); benefits/credit/2026/on.json), $378 less 4% of
  $10,953 over $29,047, is nothing. Instalments of a quarter of $3,110.78, $3,110.78 in all (none after the death).
- December 31, 2027, in order. The TFSA: 2027's $7,000 of new room (registered/tfsa.json) leaves it $3,000 over: $360.
  The death: the RRSP's $10,000 is income (s. 146(8.8)); the fund is deemed sold for $20,000 (s. 70(5)): a $100,000
  capital loss, $50,000 allowable (the inclusion rate, tax/personal/2026/federal.json) and, with no gains, a $50,000 net
  capital loss. The year's other income is $31,500 of interest (5% of $630,000) and the RRSP's $10,000: total and net
  income $41,500 (line 15000, 23600); $41,500 of the loss comes off it (line 25300, s. 111(2)), taxable income nil: no
  tax and no minimum tax (s. 127.55(c)). The $8,500 left is carried back to 2026 (s. 111(2), T1A), against any income
  there: 2026's taxable income $31,500. Federal 14% × $31,500 = $4,410 − $2,303.28 = $2,106.72; Ontario 5.05% × $31,500
  = $1,590.75 − $655.94 = $934.81, past the reduction's $600; the health premium at $31,500, $300. $3,341.53, so the
  carry-back gives back $1,769.25. The final return owes nothing, so the $3,110.78 of instalments come back too; the
  plan's last year settles both on December 31.
- Chequing: $52,800 + $889.22 + $339.50 − $3,110.78 − $360 + $10,000 (the RRSP) + $3,110.78 + $1,769.25 = $65,437.97.
- Probate: chequing at the death, before the RRSP passes and the final return's refunds, $50,557.94, the bonds' $661,500
  and the fund's $20,000: $732,057.94, $15 for each $1,000 or part over $50,000 (Estate Administration Tax Act, 1998 s.
  2(6.1); tax/estate/on.json): 683 × $15 = $10,245. The TFSA and the RRSP name beneficiaries, outside the estate.

Re-checked 2026-12-05, the refund's booking only: the last year's loss carried back is decided after the run
(docs/model/projection.md, Carry-backs decided after the run), its figures the same: its $1,769.25 is the estate's after
the plan, in 2027's `taxOwing` and `reassessedTax` (-$1,769.25), out of its `taxRefunds` ($4,000 left) and the closing
chequing.
