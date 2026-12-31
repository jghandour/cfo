Checked by hand 2026-12-06, before the engine ran, against ITA s. 89(1) "general rate income pool" (A, C to G, and B,
the specified future tax consequences) and "excessive eligible dividend designation" (a), s. 111(1)(a), s. 125(5.1)(a),
s. 157(1.2), s. 181.2(3) and s. 185.1(1), (2) (src/test/resources/law), when the GRIP's tranches came to be sized by the
year-end pool (docs/model/corporations.md, The pools' room). The request changed with it: the refit costs $650,000, not
$700,000. The scenario was first checked 2026-11-12 with the $100,000 loss, when a pool dividend was sized by the GRIP
at the year's start and the plan elected its excess; under the year-end pool that loss leaves the pool nil and the pool
dividend nil, so the loss is halved to leave the pool part of its room after the carry-back, which is what the scenario
is for. Its history is in git.

corporation-loss-carry-back-grip-elected with the eligible dividend a pool dividend and the loss half as large: on
December 1, 2027 HoldCo pays Alex what its GRIP leaves (`GENERAL_RATE_INCOME_POOL`), beside the $362,000 non-eligible
dividend, in the year whose own loss is carried back.

- 2026 as there: $600,000 of taxable income, $500,000 of it within the limit, $84,979.45 of tax (federal $60,000,
  Ontario $24,979.45). Its GRIP adds 72% × $100,000 = $72,000 (D). Year-end capital $10,515,020.55, over $10 million.
- 2027: $600,000 − $650,000, a $50,000 non-capital loss, carried back to 2026 (s. 111(1)(a)): 2026's taxable income
  becomes $550,000, $500,000 within the limit. Federal 38% × $550,000 − 10% × $550,000 − 19% × $500,000 − 13% × $50,000
  = $209,000 − $55,000 − $95,000 − $6,500 = $52,500; Ontario 11.5% × $550,000 − $44,020.55 = $19,229.45; $71,729.45, so
  $13,250 comes back (owed at 2027's end).
- 2027's GRIP at the year's end, "A – B": A = C + D + E + F − G = $72,000 (C, 2026's pool) + $0 (D, no taxable income)
  + $0 + $0 − $0 (G, 2026 paid no eligible dividend) = $72,000, "before taking into consideration the specified future
    tax consequences"; B = H × (I − J) = 72% × (the $100,000 of 2026's full rate taxable income before the carry-back −
    the $50,000 after it) = $36,000. The pool closes at $36,000.
- The pool dividend's room is that year-end pool (s. 89(1) "excessive eligible dividend designation" (a): B, "the
  greater of nil and the corporation's general rate income pool at the end of the taxation year"), less the year's
  eligible dividends before it (none): $36,000. HoldCo pays Alex $36,000 eligible on December 1. A = $36,000 = B', so
  the excessive designation (A − B') × C/A is nil: nothing to elect under s. 185.1(2), no Part III.1 (s. 185.1(1)), no
  warning. Schedule 55: eligible dividends paid $36,000, GRIP $36,000, excessive designation and election nil. (Sized by
  the GRIP at the year's start, as before, it would have paid $72,000 and elected $36,000 of it.) The 2027 dividends to
  Alex: $36,000 eligible, $362,000 non-eligible.
- 2027's year-end capital (s. 181.2(3)(a)): $10,515,020.55 − $50,000 − $362,000 − $36,000 + $13,250 = $10,080,270.55,
  over $10 million, as 2026's is: 2027 pays monthly (s. 157(1.2)(b); `qualifiesForQuarterly` false). 2028 the same.
- Alex's 2027 return (no other income; 2026's tables, the plan's inflation nil): taxable income 1.38 × $36,000 + 1.15 ×
  $362,000 = $49,680 + $416,300 = $465,980. Federal: $127,749.45 on the brackets, less the basic personal amount at its
  floor ($14,829 × 14% = $2,076.06, income past the 33% bracket) and the dividend credits, 6/11 of the eligible gross-up
  ($7,461.82) and 9/13 of the non-eligible one ($37,592.31): $127,749.45 − $2,076.06 − $45,054.13 = $80,619.26. Ontario:
  $53,246.96 on the brackets, less $655.94 of credits, $52,591.02; the surtax tier by tier, 20% × $46,773.02 = $9,354.60
  and 36% × $45,145.02 = $16,252.21; less its credits, 36.3158% of the eligible gross-up ($4,968.00) and 15.2283% of the
  non-eligible one ($8,268.97, the rate from 2027): $64,960.86; the health premium $900. $146,480.12.
- 2028's business limit is ground by 2027's taxable capital employed in Canada (s. 125(5.1)(a)): line 415 0.225% ×
  $80,270.55 = $180.61, $181; 2E $500,000 × $181 ÷ $90,000 = $1,005.56, $1,006, so the limit is $498,994 and $1,006 of
  the $600,000 moves to the general rate: federal (19% − 13%) × $1,006 = $60.36 more, Ontario 9.3% × $1,006 = $93.56
  more (its 2028 small business rate 2.2%): $82,500 + $153.92 = $82,653.92. Its GRIP: C $36,000 + D 72% × $101,006 =
  $72,724 (Schedule 53 in dollars) − G $36,000 (2027's eligible dividend, none of it excessive) = $72,724.

Alex's estate isn't worked here.

The engine, re-recorded alone after the working above, gives these figures: 2027's GRIP $36,000 (line 560's $36,000 off
$72,000, `lossCarryBackReductions.grip`), the pool dividend $36,000 eligible, Schedule 55 eligible dividends paid and
GRIP $36,000 with nothing excessive or elected, no warning, the carry-back's refund $13,250, Schedule 33 $10,080,270
(the T2's whole dollars) and monthly, Alex's 2027 tax $146,480.12; 2028's line 415 $181, its limit $498,994, its tax
$82,654 (the T2's lines in whole dollars: the federal small business deduction $94,809 and general rate reduction
$13,131, $60,060; Ontario's small business deduction $46,406, $22,594) and its GRIP $72,724.
