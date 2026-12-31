Checked by hand (2026-11-01), no attribution while the annuitant is a non-resident: spousal-rrsp-attribution with Sam 66
(born 1960, on OAS from 65 with 40 years of residence) and out of Canada from February 1 to April 1, 2026, so a
non-resident when the renovation's $28,571.43 comes out of the spousal RRSP on March 1; Sam dies at the end of 2028.
Worked from the request and the law; every figure agreed with the response.

- ITA s. 146(8.7)(b): s. 146(8.3) doesn't apply where the contributor or the spouse "is a non-resident at the particular
  time", the time of the payment: none of it is Alex's (spousal-rrsp-attribution: $18,000), all $28,571.43 is Sam's. No
  `SPOUSAL_ATTRIBUTION` warning.
- Sam's 2026 return: $28,571.43 + her OAS, $8,999.49 (the OAS calculator's, which its reference model checks; not worked
  here) = $37,570.92. A non-resident's tax isn't modelled (out of scope for now: docs/model/README.md, Scope): the
  return is a resident's. Federal 14% × $37,570.92 = $5,259.93, under 14% × ($16,452 + $9,208 age amount + $16,452
  spouse amount, Alex having no income + Alex's $9,208 age amount, s. 118.8); Ontario 5.05% × $37,570.92 = $1,897.33
  less 5.05% × ($12,989 + $6,342 + $11,029 + $6,342) = $1,853.45, $43.88, cleared by the tax reduction; the health
  premium $300 + 6% × $1,570.92 = $394.26 (tax/personal/2026/federal.json, on.json).
- Alex's over-contribution is spousal-rrsp-attribution's ($70, $120, $110), and Sam's plans paid to Alex at her death
  the same ($29,428.57, a $300 health premium). The later years' OAS, GIS and sales tax credits aren't worked here.
