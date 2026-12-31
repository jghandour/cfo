Checked by hand (2026-11-01), a spousal RRSP withdrawal attributed to the contributor, the year's own premium paid after
it included: Alex (66, retired, no RRSP room) contributed $10,000 in 2024 and $5,000 in 2025 to Sam's spousal RRSP
($50,000) and pays $3,000 more on June 1, 2026; Sam (64) pays a $20,000 renovation from it on March 1, 2026, attribution
allowed. A $10,000 car on March 1, 2027 comes from chequing ($100,000). Sam dies at the end of 2028, Alex at the end
of 2030. No returns or inflation. Worked from the request and the law; every figure agreed with the response.

- The withdrawal: $20,000 ÷ 0.7 = $28,571.43 (30% withheld over $15,000; Reg. 103(4), registered/rrsp.json).
- ITA s. 146(8.3): Alex includes the lesser of his spousal premiums "in the year or in one of the two immediately
  preceding taxation years" and the withdrawal. The year's premiums are all of 2026's, so the June premium, paid after
  the March withdrawal, counts: $10,000 + $5,000 + $3,000 = $18,000 (the `SPOUSAL_ATTRIBUTION` warning). Sam deducts it
  (s. 146(8.6)(b)): her income $10,571.43. spousal-rrsp-contributor-dies is this plan with s. 146(8.7)(a) taking it all
  back to Sam.
- 2026's tax: Alex's $18,000 is under his basic personal amount and age amount ($16,452 + $9,208,
  tax/personal/2026/federal.json): no tax, and what's left of his age amount, $9,208 − ($18,000 − $16,452) = $7,660,
  transfers to Sam (s. 118.8). Sam's $10,571.43 is under her basic personal amount; Ontario 5.05% × $10,571.43 under
  5.05% × $12,989 (tax/personal/2026/on.json). No tax; her $8,571.43 withheld comes back in 2027.
- Alex's over-contribution (s. 204.1(2.1), 204.2(1.1)): his $3,000 premium against no deduction limit and the $2,000
  buffer, $1,000 from June: 7 × $10 = $70 in 2026, 12 × $10 = $120 in 2027 (what s. 146(8.3) put in his income isn't
  "received by the individual", so it isn't his J in s. 204.2(1.2)). 2028: in December he receives Sam's plans (below),
  his J: 11 × $10 = $110; nothing after (H is "the amount, if any").
- 2028, Sam's death: her group RRSP ($5,000) and the spousal plan ($24,428.57) are paid to Alex, who has no RRSP to roll
  them into (`NO_ROLLOVER_ACCOUNT`), and taxed to him (s. 146(8.7)(e): no attribution at death). Alex's $29,428.57:
  federal 14% × $29,428.57 = $4,120 under 14% × ($16,452 + $9,208 + Sam's $9,208 age amount transferred); Ontario 5.05%
  × $29,428.57 = $1,486.14 less 5.05% × ($12,989 + $6,342 + $6,342) = $1,296.49, $189.65, cleared by the tax reduction
  (2 × $300); the health premium $300.
- Chequing: 2026 $100,000 − $3,000 − $70 = $96,930; 2027 − $10,000 − $120 + the $8,571.43 refund + $823 of sales tax
  credits (not worked here, nor later years') = $96,204.43.
