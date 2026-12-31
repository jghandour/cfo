Checked by hand when added (2026-11-12), before the engine ran, against ITA s. 89(1) "general rate income pool" (B, the
specified future tax consequences) and "excessive eligible dividend designation", s. 111(1)(a), s. 157(1.2), (1.4), s.
181.2(3) and s. 185.1(1), (2) (src/test/resources/law).

corporation-loss-carry-back-capital with other figures: HoldCo opens with last year's taxable capital $10,000,000 (so
2026's limit isn't ground, s. 125(5.1)(a)(i)), earns $600,000 of active business income a year, spends $700,000 on a
refit in 2027, and on December 1, 2027 pays Alex a $362,000 non-eligible dividend and a $72,000 eligible one.

- 2026: $600,000 of taxable income, $500,000 of it within the limit. Federal 38% × $600,000 − 10% abatement − 19% ×
  $500,000 − 13% × $100,000 = $228,000 − $60,000 − $95,000 − $13,000 = $60,000; Ontario 11.5% × $600,000 less its small
  business deduction on $500,000 (8.3% to June 30, 9.3% from July 1, by days 8.804110%), $69,000 − $44,020.55 =
  $24,979.45. $84,979.45. Its GRIP adds 72% × $100,000 = $72,000. Year-end capital $10,000,000 + $600,000 − $84,979.45 =
  $10,515,020.55, over $10 million.
- 2027: $600,000 − $700,000, a $100,000 non-capital loss, carried back to 2026 (s. 111(1)(a)): 2026's taxable income
  becomes $500,000, all within the limit: $45,000 + $13,479.45 = $58,479.45, and $26,500 comes back (owed at 2027's
  end). 2026's general rate income falls by $100,000, so 2027's GRIP loses B = 72% × $100,000 = $72,000: it opens at
  $72,000 and closes at $0, and the $72,000 eligible dividend is an excessive eligible dividend designation.
- That designation would draw Part III.1 of 20% × $72,000 = $14,400 (s. 185.1(1)(a)), owed at the year's end, but the
  projection elects under s. 185.1(2) to treat it as a separate taxable dividend, not eligible (DividendElections, the
  warning ELIGIBLE_DIVIDENDS_ELECTED_NON_ELIGIBLE, $72,000): it is the only eligible dividend of the year, so A = C =
  $72,000 and its own excess, (A − B') × C/A with B' the $0 year-end GRIP, is all of it (s. 89(1) (a); s.
  185.1(2)(a)(ii) caps the election there). No Part III.1, and the $434,000 is all non-eligible. So the loss year's
  Schedule 53 Part 2, which the close files and the rounds' sheet doesn't, moves nothing HoldCo owes.
- 2027's year-end capital (s. 181.2(3)(a)): $10,515,020.55 − $100,000 − $434,000 + $26,500 = $10,007,520.55, over $10
  million, as 2026's is: 2027 pays monthly (`qualifiesForQuarterly` false).

Worked first, before the engine ran, with the $14,400 of Part III.1 paid (capital $9,993,120.55, quarterly); the
engine's run showed the election, which docs/model/corporate-tax.md has, and the figures above were worked again with
it. The engine gives them to the cent. A pool dividend or a funding draw in its place is sized by the year-end pool, so
it pays only what the carry-back leaves, nothing to elect (corporation-loss-carry-back-grip-pool,
corporation-loss-carry-back-grip-funding). Alex's estate isn't worked here.
