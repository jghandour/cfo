Checked by hand when added (2026-10-30), against Income Tax Regulations s. 108(1), (1.1), (1.11) and (1.12) (read at
Justice Laws). (1) is "Subject to subsections (1.1) to (1.13)"; (1.1), "Subject to subsection (1.11)", makes an employer
whose average monthly withholding for the second calendar year before is $25,000 or more an accelerated remitter;
(1.11)(a) lets that employer elect to remit "in accordance with subsection (1)" if its average for the calendar year
before is under $25,000; and (1.12) lets an employer whose average for "either the first or the second calendar year
before" is under $3,000 remit quarterly. An employer accelerated by the second year back with the first year back under
$3,000 meets (1.11)(a), and remitting under (1) is subject to (1.12): the plan takes the opt-in (`quarterlyRemitter`) as
that election, CRA's result.

OpCo (Alex's, 60; $250,000 of cash, opted in to quarterly remitting) pays Alex a single $100,000 salary on December 15,
2026, $2,000 on December 15, 2027 and $100,000 on December 15, 2028, EI-exempt. No returns or inflation.

- 2026's pay, by hand (T4127, one pay a year, P = 1; `cpp/2026.json`, `tax/personal/2026/federal.json` and `on.json`):
  - CPP, employee and employer each: (74,600 − 3,500) × 5.95% = $4,230.45 (C), CPP2 (85,000 − 74,600) × 4% = $416 (C2).
  - F5 = C × 1/5.95 + C2 = $711.00 + $416 = $1,127.00, so A = $100,000 − $1,127 = $98,873.
  - Federal: 20.5% × $98,873 = $20,268.965 less K $3,804 (6.5% × $58,523 to the dollar), K1 14% × $16,452 = $2,303.28,
    K2 14% × ($4,230.45 × 4.95/5.95 = $3,519.45) = $492.723, K4 14% × $1,501 = $210.14: $13,458.822.
  - Ontario: 9.15% × $98,873 = $9,046.8795 less KP $2,210 (4.1% × $53,891 to the dollar), K1P 5.05% × $12,989 =
    $655.9445 and K2P 5.05% × $3,519.45 = $177.7322: $6,003.2028; surtax 20% × ($6,003.2028 − $5,818) = $37.0406; the
    health premium $750 ($72,000 to $200,000, at its cap): $6,790.2434.
  - W = $13,458.822 + $6,790.2434 = $20,249.07, and OpCo remits W + 2 × ($4,230.45 + $416) = $29,541.97 in one month.
  - OpCo's cash $250,000 − $100,000 − $4,646.45 = $145,353.55. The plan's first year stands for 2024: threshold 1,
    December 15's paid by December 25.
- 2027: $2,000, under the basic exemption: no CPP, no tax withheld; cash $143,353.55. Its average is nil (no month with
  something to remit), under $3,000. 2027's own type reads 2025, which the plan doesn't have, so 2027's own stands in
  (T4001): quarterly, with nothing to remit.
- 2028 reads 2026, $29,541.97: threshold 1 by (1.1)(a), but 2027's average is under $3,000, so the opt-in's (1.11)(a)
  election and (1.12) make it quarterly. December 15's $29,541.97 is due January 15, 2029: owed at 2028's end
  (`payrollRemittancesOwing`), cash $143,353.55 − $100,000 − $4,646.45 = $38,707.10 plus the $29,541.97 still held,
  $68,249.07; paid in 2029, leaving $38,707.10.

2026-10-30, rechecked: this check first read (1.1) as overriding (1.12) and made 2028 threshold 1 (paid by December 25,
nothing owed at the year end); a second reading finds the text gives CRA's result through (1.11)(a), as above, and the
engine is back to it.

2026-11-01: the salary's federal withholding is now the Income Tax Regulations' (ITA s. 153(1): "such amount as is
determined in accordance with prescribed rules"), not T4127's; Ontario's part is unchanged. The pay is past Schedule I's
last range for its period (or paid yearly, a period Schedule I has none for), so s. 106(1)'s proportion of the year's
expected tax, which differs from T4127's by cents (the basic personal amount unrounded, the year's tax on the year's
remuneration whole). Withheld: 2026 $20,249.08 (was $20,249.07); 2028 $20,249.08 (was $20,249.07). The return's tax
doesn't move, so what's settled the next spring (refund or balance) moves by the same, with the cash and balances after
it; each pay's figures are checked by PayrollModelComparisonTest against the model of ss. 102, 103 and 106.

2026-11-01: Ontario's part of each pay is its T2 ÷ P to the cent (O. Reg. 138/17 s. 2 takes T4127's determination for
Ontario's tax; with the federal part apart, its deduction for the pay period), not T4127's combined (T1 + T2) ÷ P less
its T1 ÷ P, which could fall a cent as the pay rose. Withheld: 2026 $20,249.07 (was $20,249.08); 2028 $20,249.07 (was
$20,249.08); what's settled the next year and the cash after it follow by the same cents.

2026-11-07, rechecked (Income Tax Regulations s. 108(1.2), (1.11), (1.12), stored in src/test/resources/law): a year
with nothing to remit has no average monthly withholding amount. (1.2) makes the average "the quotient obtained when"
the year's required amounts are "divided by (b) the number of months in the particular year ... for which such amounts
were required to be remitted": 2027's $2,000 withholds nothing, so it has no such month and no quotient, which is
neither "less than $3,000" ((1.12)(a)) nor "less than $25,000" ((1.11)(a)). It was taken as nil, under both. So:
- 2027 still stands its own pays in for 2025 (the plan doesn't have it): no average, a regular remitter, with nothing to
  remit. No figure moves.
- 2028 reads 2026's $29,541.97: threshold 1 (s. 108(1.1)(a)); its first year before, 2027, has no average, so neither
  (1.11)(a)'s election nor (1.12)'s quarters reach it. December 15's $29,541.97 is remitted in 2028 (by December 25,
  Christmas Day, so the next day that isn't a holiday, Tuesday December 26: Interpretation Act s. 26, s. 35(1)): nothing
  owed at 2028's end (`payrollRemittancesOwing` gone), cash $143,353.55 − $100,000 − $4,646.45 − $29,541.97 = $38,707.10
  (was $68,249.07, the $29,541.97 held into 2029), withdrawals $104,646.45 (was $75,104.48); 2029 opens with $38,707.10
  and pays nothing (the $29,541.97 withdrawn then is gone). The scenario no longer reaches (1.11):
  PayrollModelComparisonTest checks the election.
