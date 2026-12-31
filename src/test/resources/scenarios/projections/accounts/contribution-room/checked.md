Checked by hand (2026-11-01), RRSP and TFSA room shared by a person's plans: Alex (46) has $15,000 of RRSP room and pays
$5,000 into his RRSP and $12,000 into Sam's spousal RRSP on March 1, 2026, and $1,000 more into the spousal plan on
March 1, 2027; Sam (44) has $1,000 of RRSP room and $1,000 of TFSA room, pays $2,000 into a group RRSP and $600 into
each of two TFSAs on March 1, 2026. No income, returns or inflation; both die December 31, 2027. Worked from the request
and the law; every figure agreed with the response.

- Every premium a person pays counts against their RRSP room, their spousal-plan premiums included (ITA s. 146(5.1):
  deducted within the contributor's limit) and a group RRSP's like any other plan of theirs. Alex: $17,000 against
  $15,000, `roomRemaining` −$2,000; Sam: $2,000 against $1,000, −$1,000. No new room for 2027 (no earned income in
  2026).
- The over-contribution tax (s. 204.1(2.1), 1% a month on the cumulative excess; s. 204.2(1.1): the undeducted premiums
  less the deduction limit and the $2,000 buffer, C). 2026: Alex $17,000 − $15,000 − $2,000 = nil; Sam $2,000 − $1,000 −
  $2,000, nil. 2027: Alex's undeducted premiums are 2026's $17,000 (H) plus March's $1,000 (I): $18,000 − $15,000 −
  $2,000 = $1,000 from March to November, 9 × $10 = $90; in December his RRSP's $5,000 is deemed received before his
  death (s. 146(8.8)) and is J in s. 204.2(1.2), so nothing for December (the reading rrsp-excess-buffer-at-18 checked).
  Sam: nil.
- The final returns: Alex deducts up to his limit, $15,000 (s. 146(5)), against his RRSP's $5,000: no tax. Sam's spousal
  plan's $13,000 and group plan's $2,000 are hers (s. 146(8.7)(e): no attribution at death), less a $1,000 deduction
  (her limit): $14,000, under the basic personal amount (tax/personal/2026/federal.json): no tax.
- The TFSA room is the holder's, across all their TFSAs (s. 207.01(1), "unused TFSA contribution room"): TFSA Sam 1
  takes $600, TFSA Sam 2 only the $400 left, the other $200 staying in chequing (`TFSA_ROOM_LIMITED`). 2027's room:
  $7,000 each (registered/tfsa.json: 2026's unrounded $7,177.87 with no inflation, to the nearest $500).
- Chequing: $100,000 − $20,000 = $80,000 at the end of 2026; 2027 − $1,000 − $90 + the three RRSPs' $20,000 paid out at
  the deaths + $823 of sales tax credits (not worked here) = $99,733.
