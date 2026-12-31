Checked by hand when added (2026-12-26).

Alex (60, retired, dies December 31, 2026; no inflation) holds $10,000 in chequing (0%) and two non-registered accounts
with `distributions: TO_CASH`, so distributions remain in each account's cash holding rather than reinvesting into the
paying holding or sweeping to chequing.

- `listed` (`LISTED`, no explicit cash holding): holds `equity` ($100,000, ACB $90,000, 5% return, 2% eligible
  dividends); `TO_CASH` creates a synthetic `listed-cash` holding ($0, 0%). Over 2026, `equity` grows 5% ($5,000) and
  distributes 2% ($2,000 eligible dividends) to `listed-cash`, leaving `equity` at $103,000 (ACB unchanged at $90,000)
  and `listed-cash` at $2,000 (ACB $2,000). Account totals: income $2,000, growth $3,000, withdrawals $0, closing
  $105,000. At death (ITA s. 70(5)), `equity` realizes a $13,000 capital gain ($103,000 − $90,000) and `listed-cash`
  realizes $0.
- `summary` (`SUMMARY`): holds $50,000 invested (ACB $50,000, 6% return, 2% return of capital) and $10,000 in-account
  cash (3% interest), opening at $60,000. Over 2026, the invested balance grows 6% ($3,000) and moves $1,000 of return
  of capital to in-account cash, reducing its ACB to $49,000 (ITA s. 53(2)(h)(i.1)) and leaving $52,000 invested. The
  in-account cash earns $300 of interest (3% of $10,000) and receives the $1,000 return of capital, closing at $11,300
  (ACB $11,300). Account totals: income $1,300 ($300 interest + $1,000 return of capital), growth $2,000, withdrawals
  $0, closing $63,300 ($52,000 + $11,300). At death, the invested portion realizes a $3,000 capital gain ($52,000 −
  $49,000) and cash realizes $0.
- `chequing`: receives no swept distributions and stays at $10,000.
- Tax: Alex's 2026 taxable income is $2,760 taxable eligible dividends ($2,000 × 1.38) + $300 interest + $8,000 taxable
  capital gains (50% of $13,000 + $3,000) = $11,060, below both the federal and Ontario basic personal amounts and below
  the Ontario Health Premium threshold, so totalTax is $0.
