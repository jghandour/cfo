Checked by hand when added (2026-10-25).

Alex (70, a $1,000,000 RRIF) and Sam (60, no income) form a union on July 15, 2026; no returns or inflation. The split's
maximum is half the giver's eligible pension income × the months of the year married at any time ÷ the months of the
year (s. 60.03(1) "split-pension amount", B ÷ C): July to December, 6 ÷ 12.

- 2026: the RRIF minimum 1/(90 − 69) × $1,000,000 = $47,619.05 (registered/rrif-minimum-rates.json, Reg. 7308(4)); the
  split, all it may move (Sam's share is under the basic personal amount), $47,619.05 × ½ × 6/12 = $11,904.76 (½:
  tax/personal/2026/federal.json's pensionSplitMaximumShare). Alex's net income $35,714.29: federal
  (tax/personal/2026/federal.json) 14% × $35,714.29 = $5,000.00 less 14% × ($16,452 basic + $9,208 age + $2,000
  pension + $4,547.24 spouse, $16,452 − Sam's $11,904.76) = $4,509.01: $490.99. Ontario (tax/personal/2026/on.json)
  5.05% × $35,714.29 = $1,803.57 less 5.05% × ($12,989 + $6,342 + $1,796 + $227.24 spouse) = $1,078.39: $725.18, no tax
  reduction ($600 − $725.18), and the health premium $300. Sam pays none.
- 2027, married all year: half, $23,809.52 (that year's minimum 5% × $952,380.95 = $47,619.05).

2026-12-07, the pension split search on the pieces where the couple's tax is convex (docs/model/personal-tax.md, Pension
split stability): of the cents it files it takes the smallest within a cent of the least it filed, its promise the
couple's tax within $1.20 of the least. The splits move by that rule alone (the same moves at the pension split branch's
tip, before shares at death's line 100), nothing else read:
- 2026: Alex's split $11,904.76 to $11,904.70, the couple's tax flat there at the cent (neither return moved).
- 2027: $23,809.34 to $23,809.30; Alex's tax $451,973.15 to $451,973.19, Sam's $1,751.45 to $1,751.44, three cents more
  together.

2026-12-08, pension split searched after household claims (docs/model/personal-tax.md, Pension split stability): in 2026
with Alex's spouse amount cancelling Alex's 14% federal and 5.05% Ontario tax dollar-for-dollar across the flat region,
the tie rule picks the smaller split within a cent of the least:
- 2026: Alex's split $11,904.70 to $11,618.95; Alex's tax $1,516.17 to $1,516.18 (within the tie rule's cent window),
  after-tax estate $593,938.46 to $593,938.45.
