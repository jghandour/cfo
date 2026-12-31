Checked by hand (2026-10-31), pay into a group RRSP its owner couldn't have stopped (ITA s. 204.2(1.31), read at Justice
Laws 2026-10-31): salary-employer-rrsp with the employer's group RRSP pay $30,000 on March 15, 2026 and the group RRSP's
`couldStopContributions` false. Alex, born January 1, 1976, $20,000 of RRSP room, $100,000 of salary on December 15,
retires and dies December 31, 2026. No inflation, no returns.

- The T1-OVP (s. 204.2(1.1)): A + B + R = $20,000 (the start year's room is all in rrspRoom), C $2,000 (18 before the
  year): $22,000 allowed. From March the undeducted premiums are $30,000, $8,000 past it with D nil. The pay is a
  qualifying group plan amount (s. 204.2(1.31): a group RRSP's, for Alex's services, remitted by the employer, and not
  one Alex could have stopped), so F is $30,000 (under 2027's $35,390 dollar limit), and D (s. 204.2(1.3)) the least of
  F, F − (G − K) = $30,000 − ($20,000 − nil) = $10,000, and the $8,000: $8,000. The cumulative excess is nil each month,
  so no tax (December's premiums are nil: J takes the $30,000 deemed received at the death, s. 204.2(1.2), 146(8.8)).
  With the default (`couldStopContributions` true, as before), F is nil and the $8,000 is taxed 1% a month for March to
  November: $720 (the projection with the default gives it).
- The room: contributed $30,000, opening $20,000, the deduction all it can on the final return, the lesser of the
  $30,000 and the $20,000 limit: $20,000; $10,000 carried forward, and $20,000 − $30,000 = −$10,000 left.
- Payroll (cpp/2026.json, ei/2026.json): CPP on $130,000 of pensionable pay (the group pay is pensionable), capped:
  5.95% × ($74,600 − $3,500) = $4,230.45 ($3,519.45 base, $711 first additional) and CPP2 4% × ($85,000 − $74,600) =
  $416; EI on the $100,000 of salary alone (pay into a group RRSP isn't insurable), capped: 1.63% × $68,900 = $1,123.07.
  Total $5,769.52, as in salary-employer-rrsp, and the same $20,023.78 withheld on the salary (no tax is withheld on pay
  into an RRSP, T4127's F).
- The return (tax/personal/2026/federal.json, on.json): total income $100,000 + $30,000 + the group RRSP's $30,000 taxed
  at death = $160,000, less the $20,000 RRSP deduction and the enhanced CPP $711 + $416 = $1,127: $138,873. Federal: 14%
  × $58,523 = $8,193.22 + 20.5% × $58,522 = $11,997.01 + 26% × $21,828 = $5,675.28, $25,865.51, less 14% × ($16,452 +
  $3,519.45 + $1,123.07 + $1,501) = $3,163.37: $22,702.14. Ontario: $2,721.50 + 9.15% × $53,894 = $4,931.30 + 11.16% ×
  $31,088 = $3,469.42, $11,122.22, less 5.05% × ($12,989 + $3,519.45 + $1,123.07) = $890.39: $10,231.83; surtax 20% ×
  $4,413.83 + 36% × $2,785.83 = $1,885.66 (their sum, $1,885.6648, to the cent): $12,117.50; the health premium's $750
  cap. Total $35,569.64, $15,545.85 settled after the $20,023.78 withheld.
- Chequing: the net pay $100,000 − $5,769.52 − $20,023.78 = $74,206.70 and the group RRSP's $30,000 paid out at the
  death, less the $15,545.85: $88,660.84. Probate on the will's $74,206.70 (the RRSP passes outside it): 1.5% of $25,000
  ($24,206.70 over $50,000, to the next $1,000) = $375.

2026-11-01: the salary's federal withholding is now the Income Tax Regulations' (ITA s. 153(1): "such amount as is
determined in accordance with prescribed rules"), not T4127's; Ontario's part is unchanged. The pay is past Schedule I's
last range for its period (or paid yearly, a period Schedule I has none for), so s. 106(1)'s proportion of the year's
expected tax, which differs from T4127's by cents (the basic personal amount unrounded, the year's tax on the year's
remuneration whole). Withheld: 2026 $20,023.79 (was $20,023.78). The return's tax doesn't move, so what's settled the
next spring (refund or balance) moves by the same, with the cash and balances after it; each pay's figures are checked
by PayrollModelComparisonTest against the model of ss. 102, 103 and 106.
