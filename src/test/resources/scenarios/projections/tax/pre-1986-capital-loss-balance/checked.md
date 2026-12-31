# A pre-1986 capital loss balance from the plan's opening

Checked on 2026-11-29 from the law, before reading the response's lines (the tax itself is the calculator's). Alex, 70
at the start (born January 1, 1956), a RRIF of $600,000 and no gains; the opening gives a 1984 net capital loss of
$5,000 (`netCapitalLosses`) and a pre-1986 capital loss balance of $3,000 (`pre1986CapitalLossBalance`, s. 111(8)); no
inflation or returns. Alex dies in 2029 (life expectancy 73).

- 2026: the RRIF minimum 1/(90 − 70) × $600,000 = $30,000 (Reg. 7308(4)), no taxable gains, so line 25300 is (b) alone:
  the least of $2,000 (tax/personal/2026/federal.json's pre1986CapitalLossLimit, s. 111(1.1)(b)(i)), the balance $3,000
  and the losses, $2,000. Taxable income $28,000. Next year's balance $3,000 − $2,000 = $1,000; the 1984 loss $3,000.
- 2027: the balance, $1,000, is the least: line 25300 $1,000; the balance nil, the 1984 loss $2,000.
- 2028, the year before death: s. 111(2)(b) replaces (b), so line 25300 takes the rest of the loss, $2,000, off any
  income (net income $29,154.82, taxable $27,154.82).
- 2029, the year of death: nothing left to claim.
