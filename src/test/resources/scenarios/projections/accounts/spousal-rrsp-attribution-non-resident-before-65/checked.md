Checked by hand (2026-11-15), no attribution while the annuitant is a non-resident before 65:
spousal-rrsp-attribution-non-resident with Sam 60 (born 1966, OAS from 65, which the plan never reaches; she dies at the
end of 2028), out of Canada from February 1 to April 1, 2026, a period of non-residence ended before her 65th birthday
that the plan once refused. A non-resident when the renovation's $28,571.43 comes out of the spousal RRSP on March 1.
2026 worked from the request and the law before the engine ran; every figure agreed with the response.

- The withdrawal: $20,000 ÷ 0.7 = $28,571.43 (30% withheld over $15,000, $8,571.43; Reg. 103(4), registered/rrsp.json).
- ITA s. 146(8.7)(b): s. 146(8.3) doesn't apply where the contributor or the spouse "is a non-resident at the particular
  time", the time of the payment: none of it is Alex's, all $28,571.43 is Sam's. No `SPOUSAL_ATTRIBUTION` warning.
- Sam's 2026 return: $28,571.43 (no OAS, no age amount). A non-resident's tax isn't modelled (docs/model/README.md,
  Scope): the return is a resident's. Federal 14% × $28,571.43 = $4,000.00, under 14% × ($16,452 + $16,452 spouse
  amount, Alex having no income); Ontario 5.05% × $28,571.43 = $1,442.86, under 5.05% × ($12,989 + $11,029 spouse
  amount + Alex's $6,342 age amount transferred, s. 9(17)); the health premium 6% × $8,571.43, at most $300: $300
  (tax/personal/2026/federal.json, on.json). $300.
- Alex's over-contribution is spousal-rrsp-attribution's ($70 in 2026, `RRSP_OVER_CONTRIBUTION_TAX`).

The later years (the refund, Sam's death in 2028) are the engine's, not worked by hand.
