# A spousal RRSP moved into the annuitant's own RRSP

Checked by hand 2026-10-30, worked before the engine ran. Sam (born 1962-01-01, retired, dies at the end of 2026) has a
spousal RRSP Alex contributed to ($10,000; $8,000 of it paid in 2025) and an RRSP of their own ($3,000). Alex (born
1960-01-01, retired, dies at the end of 2027) has $100,000 in chequing and no RRSP. No returns, no inflation, no
pensions. Attribution is allowed (no hold). In 2026: $1,800 is paid from Sam's RRSP on January 15, the whole spousal
RRSP moves into Sam's RRSP on February 2, and $4,000 is paid from Sam's RRSP on March 2.

The rules (read at laws-lois.justice.gc.ca 2026-10-30): the transfer is a spousal RRSP's to "a registered retirement
savings plan ... under which the transferor is the annuitant" (s. 146(16)(a)): not income, not a premium. An RRSP "that
has received a payment out of or a transfer from a registered retirement savings plan ... that was a spousal or
common-law partner plan in relation to the taxpayer" is one itself (s. 146(1) "spousal or common-law partner plan"
(a)(ii)), so from February 2 Sam's RRSP is Alex's spousal plan. An amount "in respect of a registered retirement savings
plan that is a spousal or common-law partner plan in relation to a taxpayer" is the contributor's income up to "the
total of all amounts each of which is a premium paid by the taxpayer in the year or in one of the two immediately
preceding taxation years to a registered retirement savings plan under which the taxpayer's spouse ... was the
annuitant" (s. 146(8.3)); not the amount at the annuitant's death (s. 146(8.7)(e)). Withholding on a lump sum up to
$5,000 is 10% (Reg. 103(4), registered/rrsp.json).

2026:
- January 15: $1,800 ÷ 0.9 = $2,000 withdrawn, $200 withheld: Sam's RRSP $1,000. It isn't a spousal plan yet, so it's
  Sam's income.
- February 2: $10,000 moves directly (`personal.transferredDirectly`, the spousal RRSP's withdrawals): Sam's RRSP
  $11,000, no room used, nothing withheld or taxed.
- March 2: $4,000 ÷ 0.9 = $4,444.44 withdrawn, $444.44 withheld: Sam's RRSP $6,555.56. Out of Alex's spousal plan now,
  it's Alex's up to his premiums in 2024-2026, $8,000: all $4,444.44 (the SPOUSAL_ATTRIBUTION warning on Sam's RRSP).
- Sam's death: the $6,555.56 left is paid to Alex, who has no RRSP to roll it into, and taxed to him (the
  NO_ROLLOVER_ACCOUNT warning); chequing takes it. Not attributed.
- Alex: $4,444.44 + $6,555.56 = $11,000 of income, under his credits ($16,452 basic and the age amount): no tax. Sam:
  $2,000, no tax; the $644.44 withheld comes back in 2027.

2027: chequing $106,555.56 + $644.44 refunded + $600.50 of sales tax credits = $107,800.50; nothing else (the credits
not worked here; transfer-between-annuitants-plans has the same).

Before this, the transfer moved as a taxed withdrawal from the spousal RRSP and a contribution to Sam's RRSP, and the
March withdrawal was Sam's.
