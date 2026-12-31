# Transfers between one person's own TFSAs and own RRSPs

Checked by hand 2026-10-30. Alex (born 1976-01-01, no income, dies at the end of 2027) has $1,000 of TFSA room and no
RRSP room at the start, two TFSAs ($20,000 and nil) and two RRSPs ($10,000 and nil); returns and inflation 0. On March
2, 2026 the budget moves $15,000 from one TFSA to the other and the whole of one RRSP to the other.

The rules (read at laws-lois.justice.gc.ca 2026-10-30): a transfer "directly to another TFSA, the holder of which is the
particular individual" is a qualifying transfer (ITA s. 207.01(1)), left out of the contributions and the distributions
in "unused TFSA contribution room" (D and B) and "excess TFSA amount" (A, C, E); an RRSP's property transferred before
maturity to another RRSP "under which the transferor is the annuitant" (s. 146(16)(a)) isn't income (c), gives no
deduction (d) and isn't a premium (e).

2026:
- The TFSAs: $20,000 - $15,000 = $5,000 and $15,000. The whole $15,000 moves though the room is $1,000: no room used,
  `roomRemaining` $1,000.
- The RRSPs: the balance is the whole $10,000 (nothing withheld on a transfer), so nil and $10,000; no withdrawal in
  income, no contribution, no deduction, no excess.
- Each source's row: out $15,000 and $10,000, all of it `personal.transferredDirectly` (in `withdrawals` too, as
  `unlocked` is, but not taxed); each target's deposits the same.
- No income, so no tax; the budget's transfers $25,000. The chequing account gets nothing.

2027:
- TFSA room: $1,000 carried in, new room the year's limit ($7,000: 2026's at 0 inflation) plus 2026's withdrawals
  outside qualifying transfers (none): $8,000.
- At death the RRSP's $10,000 is income on the final return (s. 146(8.8)), under the basic personal amounts: no tax.
  It's paid to the chequing account, with the year's sales tax credits.
- The estate: the TFSAs ($20,000) and the RRSP ($10,000) pass outside it ($30,000); in it the chequing account's $600.50
  (its $10,600.50 less the RRSP's $10,000, paid outside the estate), under $50,000, so no estate administration tax.

Before the fix (as the code read) the TFSA transfer stopped at the $1,000 of room and booked a withdrawal (room back in
2027), and the RRSP transfer was a withdrawal taxed and withheld on, and a contribution over no room. The sales tax
credits ($600.50: the GST/HST credit's $222.50 and Ontario's $378, on 2026's nil income) are regression values, not
checked here.
