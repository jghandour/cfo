Checked by hand when added (2026-11-12): the dividend's split and what HoldCo can pay worked from the law before the
engine ran; Alex's tax worked after, from the 2026 tables.

HoldCo (Alex's; $60,000 of cash, a $20,000 GRIP, no income, no stated capital) declares a $100,000 eligible dividend to
Alex on July 1, 2026; no returns or inflation; Alex dies in 2027.

- What it can pay: a corporation can't pay a dividend if it then couldn't pay its liabilities as they come due, or its
  assets would be worth less than its liabilities and stated capital (OBCA s. 38(3)). It has no liability but the tax on
  what it pays: the eligible dividends past its year-end GRIP are an excessive designation (ITA s. 89(1), (a)), whose
  Part III.1 tax (s. 185.1(1)(a), 20%) it elects away (s. 185.1(2)), so none is a liability. It pays $60,000, its cash;
  $40,000 isn't paid (DIVIDENDS_NOT_PAID $40,000).
- The election: A, the eligible dividends paid, $60,000; B, the GRIP at the year end, $20,000; the excess $40,000 (s.
  89(1) "excessive eligible dividend designation" (a)), deemed a separate taxable dividend other than an eligible one
  (s. 185.1(2)(b)) received by Alex ((c)). Alex receives $20,000 eligible and $40,000 non-eligible
  (ELIGIBLE_DIVIDENDS_ELECTED_NON_ELIGIBLE $40,000); no Part III.1 tax (Schedule 55: line 150 $60,000 designated, line
  160 the $20,000 GRIP, the excessive designation $40,000, all of it elected on line 180).
- Alex's 2026 taxable dividends $20,000 × 1.38 + $40,000 × 1.15 = $73,600 (s. 82(1)(b)). Federal: $58,523 × 14% +
  $15,077 × 20.5% = $11,284.005, less the basic personal amount $16,452 × 14% = $2,303.28 and the dividend tax credits
  $7,600 × 6/11 + $6,000 × 9/13 = $8,299.30 (s. 121): $681.43. Ontario's tax is nil (its credits exceed it); its health
  premium on $73,600 is $750 (Taxation Act, 2007 s. 24(2)). Total $1,431.43.

Before the cap left out the tax the election removes, the first run's Part III.1 tax on the $80,000 excess held the
dividend at $53,333.33 (the cash less 20% of its part past the GRIP), and the cap never rose.
