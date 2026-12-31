# Transfers between one annuitant's RRSPs, spousal RRSPs and RRIFs

Checked by hand 2026-10-30, written before the engine ran. Alex (born 1961-01-01, retired, dies at the end of 2027) has
an RRSP ($5,000), two spousal RRSPs Sam contributed to (nil and $2,000, no contributions in the window), and two RRSPs
converted to RRIFs from 2026 ($4,000 and nil). Sam (born 1961-01-01, nothing of their own) dies at the end of 2026. No
returns, no inflation, no RRSP room. On March 2, 2026 the budget moves $1,000 from the RRSP to a spousal RRSP, the whole
of one spousal RRSP to the other, $1,000 from the RRSP to a RRIF and the whole of one RRIF to the other.

The rules (read at laws-lois.justice.gc.ca 2026-10-30): an RRSP may transfer its property before maturity "to a
registered retirement savings plan or registered retirement income fund under which the transferor is the annuitant" (s.
146(16)(a)), not income (c), no deduction (d), not a premium; a spousal RRSP's annuitant is Alex, so both an own RRSP
into a spousal one and a spousal one into another of the same contributor's qualify, and the spousal plan stays Sam's
spousal plan (s. 146(1) "spousal or common-law partner plan" (a)(ii)). A RRIF transfers to "another registered
retirement income fund of the annuitant" (s. 146.3(2)(e)), not income nor deductible (s. 146.3(14.2)), keeping enough to
pay "the minimum amount under the fund for the year" less what it paid out before (s. 146.3(2)(e.1), (e.2)).

2026:
- The RRSP: $5,000 − $1,000 − $1,000 = $3,000; the spousal RRSPs nil and $1,000 + $2,000 = $3,000 (the whole balance
  moves, nothing withheld); each move `personal.transferredDirectly`, not a withdrawal in income nor a contribution: no
  RRSP room used, nothing deducted, no excess, and no attribution (no premium of Sam's).
- The RRIFs: Alex is 65 on January 1, so each minimum is 1 ÷ (90 − 65) = 4% (Reg. 7308(3)) of its January 1 value: $160
  and nil. The balance transfer keeps the $160: $3,840 moves; the RRIF that received opens the year at nil, so its
  minimum is nil though it closes at $1,000 + $3,840 = $4,840. December 31 pays the $160 minimum into chequing, the
  year's only income (pension income at 65): no tax.

2027 (Sam died, so Alex is single; everything on the final return):
- The RRIF's minimum: 1 ÷ 24 (age 66) × $4,840 = $201.67, paid December 31.
- At the death, the RRSP's $3,000, the spousal RRSP's $3,000 and the RRIF's $4,638.33 are income (s. 146(8.8),
  146.3(6)), $10,840 with the minimum: under the basic personal amounts, no tax.
- The estate: the RRSP, the spousal RRSP and the RRIF pass outside it ($10,638.33); in it chequing's $11,600.50 less
  those: $160 + $201.67 of minimums and the year's sales tax credits ($600.50, on income as without the transfers),
  $962.17, under $50,000, so no estate administration tax.
- The same plan without the transfers, run to compare: each year's income is the same ($160 and $10,840; 2027's minimum
  is $3,840 ÷ 24 = $160 there, the rest deemed at the death), and nothing else differs but the five accounts, the
  transfers, 2027's required withdrawals ($160) and the estate's split ($10,680 outside, $920.50 in).
