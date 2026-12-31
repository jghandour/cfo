Checked by hand when added (2026-11-12), before the engine ran, against ITA s. 89(1) "general rate income pool" (B, the
specified future tax consequences) and "excessive eligible dividend designation" (a), s. 111(1)(a), s. 157(1.2), s.
181.2(3) and s. 185.1(1)-(3) (src/test/resources/law). The draws' eligible parts, 2027's and 2028's, were worked again
2026-12-06, from the law before the re-recorded figures were read, when the GRIP's tranches came to be sized by the
year-end pool (docs/model/corporations.md, The pools' room; the dated paragraph at the end).

corporation-loss-carry-back-grip-funding with both a declared eligible dividend and a draw in the loss year, the loss
half as large: the refit costs $650,000, HoldCo declares a $72,000 eligible dividend to Alex on March 1, 2027 (no
December dividend), and Alex's bill of June 1, 2027 is $200,000, drawn from HoldCo, its GRIP first, then non-eligible.

- 2026 as there: $84,979.45 of tax, its GRIP $72,000, year-end capital $10,515,020.55.
- 2027: $600,000 − $650,000, a $50,000 non-capital loss, carried back to 2026 (s. 111(1)(a)): 2026's taxable income
  becomes $550,000, $500,000 within the limit. Federal 38% × $550,000 − 10% × $550,000 − 19% × $500,000 − 13% ×
  $50,000 = $209,000 − $55,000 − $95,000 − $6,500 = $52,500; Ontario 11.5% × $550,000 − $44,020.55 = $19,229.45;
  $71,729.45, so $13,250 comes back (owed at 2027's end). 2027's GRIP loses B = 72% × $50,000 = $36,000: it opens at
  $72,000 and closes at $36,000 (2027 adds nothing, its taxable income nil; 2026 paid no eligible dividend).
- The declared dividend designates $72,000 eligible on March 1. The room the law measures the year's eligible dividends
  against is the year-end pool (s. 89(1) "excessive eligible dividend designation" (a), B: "the greater of nil and the
  corporation's general rate income pool at the end of the taxation year"), $36,000, and the March designation, whole,
  takes past it, so the draw of June 1 has no GRIP left to draw eligible: all of it is non-eligible, whatever part of
  the March dividend is later elected (the election treats the excess as a separate taxable dividend, s. 185.1(2)(b);
  the designation was made; and were the room measured after the election, which deems the March dividend $36,000, s.
  185.1(2)(a), it would be $36,000 − $36,000, nil all the same). A = $72,000, B' = $36,000 (the year-end GRIP), the
  excessive designation (A − B') × C/A = $36,000 of the March dividend (s. 89(1), (a)), the share 0.5. HoldCo elects it
  (s. 185.1(2); Alex concurs, (3)): Alex receives $36,000 eligible and $36,000 non-eligible on March 1, no Part III.1 is
  payable, Schedule 55's eligible dividends paid (line 150) are $72,000, its excessive designation and line 180's
  election $36,000, and the warning ELIGIBLE_DIVIDENDS_ELECTED_NON_ELIGIBLE is for $36,000.
- 2027's year-end capital (s. 181.2(3)(a)): $10,515,020.55 − $50,000 − $72,000 − D + $13,250 = $10,406,270.55 − D, with
  D the draw, over $10 million for any D under $406,270.55, so 2027 pays monthly (s. 157(1.2)(b)).

D's cents are read from the engine: the bill less what the household holds on June 1 (what's left of the March dividend)
and what it keeps back for the dividend's tax, which the funding works out with the household's tax, not a rule of the
corporation's.

The engine gives these figures to the cent: D = $128,000 (the bill less the March dividend, which the household holds
whole on June 1), HoldCo's 2027 dividends to people $36,000 eligible and $164,000 non-eligible, Schedule 55's eligible
dividends paid $72,000 and elected $36,000, Part III.1 nil, the warning for $36,000, 2027's Schedule 33 $10,278,270.55
and monthly.

The funding's capacity takes the GRIP off for the March dividend's eligible designation whole, its elected part included
(DefaultCorporateProjector.dividendCapacity), from the year-end pool: $36,000 − $72,000, nil.

- 2028, the year Alex dies (December 31): its business limit is ground by 2027's taxable capital employed in Canada (s.
  125(5.1)(a)): line 415 0.225% × $278,270.55 = $626.11, $626; 2E $500,000 × $626 ÷ $90,000 = $3,477.78, $3,478; the
  limit $496,522, and $103,478 of the $600,000 at the general rate. Its GRIP at the year's end: C $36,000 + D 72% ×
  $103,478 = $74,504 (Schedule 53 in dollars) − G, 2027's eligible dividends less its excessive designations, $36,000
  (the March dividend's $72,000 less the $36,000 designated past the pool; or, after the election, the dividend deemed
  $36,000 by s. 185.1(2)(a) and the designation recomputed on it nil: $36,000 both ways) = $74,504.
- What the household needs in 2028 is drawn from HoldCo, the GRIP first: draws of May 1 and September 15, their sizes
  read from the engine as D's are ($49,603.07 and $50,426.08, $100,029.15). Their eligible parts are the year-end pool,
  $74,504, less the year's eligible dividends before each (none before the first): the May draw all eligible,
  $49,603.07; the September one $74,504 − $49,603.07 = $24,900.93 eligible and its other $25,525.15 non-eligible. A =
  $74,504 = B', so nothing is excessive or elected; Schedule 55's eligible dividends paid $74,504.
- Alex's 2028 return (2026's tables, the plan's inflation nil): taxable income 1.38 × $74,504 + 1.15 × $25,525.15 =
  $102,815.52 + $29,353.92 = $132,169.44. Federal $24,122.58 on the brackets, less the basic personal amount $16,452 ×
  14% = $2,303.28 and the dividend credits, 6/11 of the eligible gross-up $15,442.65 and 9/13 of the non-eligible one
  $2,650.69: $3,725.96. Ontario $10,374.10 on the brackets, less $655.94 of credits, $9,718.16; the surtax 20% ×
  $3,900.16 + 36% × $2,272.16 = $780.03 + $817.98 = $1,598.01; less its credits, 36.3158% of the eligible gross-up
  $10,281.55 and 15.2283% of the non-eligible one $583.06, $10,864.61: $451.56; the tax reduction 2 × $300 − $451.56 =
  $148.44: $303.12; the health premium $750. $4,779.08.
- The shares at death take the loss carry-back way; their wind-up after the death is the corporation's next year, whose
  GRIP starts from 2028's $74,504 less G, 2028's eligible dividends, $74,504: none of the wind-up's dividend can be
  eligible. Had the 2028 draws drawn none eligible, $74,504 of it would have been. In the estate's top bracket the
  difference is, federally, (1.15 × 33% − 9/13 × 15%) − (1.38 × 33% − 6/11 × 38%) = 27.5654% − 24.8127% = 2.7527%, and
  in Ontario, the surtax's 56% on the tax before the credits, (1.15 × 13.16% × 1.56 − 15.2283% × 15%) − (1.38 × 13.16% ×
  1.56 − 36.3158% × 38%) = 21.3248% − 14.5308% = 6.7940%: 9.5466% × $74,504 = $7,112.61 more tax on the shares.

Alex's estate isn't otherwise worked here.
