Checked by hand when added (2026-12-05).

Alex and Sam, a couple. Alex is paid $100,000 in each of 2026 and 2027 and dies on July 1, 2027; Sam is paid $60,000 a
year and lives to 2029. In 2027 Alex gives $90,000 naming Alex the donor (March 1) and the couple $10,000 naming no one
(April 1). What this scenario pins is whose gifts go back (the owner, 2026-12-03: named donors only) and that what stays
is the survivor's; each year's tax before gifts is the tables' and the personal tax model's, as in
`gifts-carried-back-last-death` (Alex's 2026 and 2027 returns are the same).

- 2027: the household's $100,000 of gifts are claimed on one return, Alex's final return, $45,304.85 (as in
  `gifts-carried-back-last-death`); Sam's claims none. $54,695.15 is left. Of the household's gifts Alex made $90,000
  (`giftsMadeByThem`: the gift naming Alex; the unnamed one was given while Alex had a spouse, so it stays the
  couple's); of them, what the year leaves goes back first (docs/model/personal-tax.md, Conventions, Gifts ordering):
  the year's claims are taken from the couple's $10,000 first, leaving $54,695.15 of Alex's.
- 2026, the year before, reassessed: Alex claims as much as its federal tax can use, $200 + ($13,113.74 − $28) / 29% =
  $45,323.23 (29% × $45,123.23 = $13,085.74), within the $54,695.15: no federal tax left. Ontario: $10.10 + 11.16% ×
  $45,123.23 = $5,045.85 of credit, $5,946.96 − $5,045.85 = $901.11 and the $750 premium: $1,651.11. Sam's 2026 claim
  stays as assessed, none. The refund: $19,836.49 − $1,651.11 = $18,185.38 (`giftCarryBacks.p1`).
- 2027 filed again: the $45,323.23 that went back is out of the year's pool ($100,000 − $45,323.23 = $54,676.77), each
  claim held at what it first chose (Alex $45,304.85, Sam none), leaving $9,371.92, the couple's, carried to Sam.
- 2028: Sam claims the $9,371.92: federal $28 + 29% × $9,171.92 = $2,687.86, Ontario $10.10 + 11.16% × $9,171.92 =
  $1,033.69; Sam's tax $7,075.64 − $3,721.55 = $3,354.09.
- The refund is booked with the deceased's balance of the year of death, owed at its end and paid the next year (the
  death not the plan's last): 2027's `taxOwing`, -$37,793.54, is the $18,185.38, Alex's final return's own $18,552.21
  (as in `gifts-carried-back-last-death`) and Sam's balance, $1,055.95 (read from the response: Sam's withholding less
  Sam's tax, no gift in it); 2028's `taxRefunds` receive it.
