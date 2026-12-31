Checked by hand (2026-10-29), a death on the last day of the corporation's taxation year: Alex, 60, single, retired,
holds all of HoldCo (cash of $80,000 at 5%; his shares' cost and paid-up capital $0) and dies December 31, 2026, the day
HoldCo pays him a $10,000 non-eligible dividend. The engine's corporations have calendar fiscal years and its deaths
fall on December 31, so the death ends both his year and HoldCo's: the shares are valued after the year's corporate tax,
its dividend refund and the dividend paid that day. The expected figures were worked out before the engine was run;
every one agreed.

- HoldCo's interest: the account grows at 1.05^(days/365); the dividend leaves on December 31, so $80,000 ×
  1.05^(364/365) − $10,000, grown one more day, is $73,998.66 at the year end: $3,998.66 of interest (s. 12(1)(c)), all
  aggregate investment income (s. 129(4)).
- Its Part I tax (T2, Schedule 500; tax/corporate/2026/federal.json and on.json): federal 38% (s. 123(1)(a)) $1,519.49,
  less the 10% abatement (s. 124(1)) $399.87, no general rate reduction (investment income isn't full rate taxable
  income, s. 123.4(1)), plus the refundable tax 10 2/3% (s. 123.3) $426.52: $1,546.14; Ontario's general rate, 11.5%
  (Taxation Act, 2007 (Ontario), Part III; Schedule 500) $459.85. Total $2,005.99.
- Its non-eligible RDTOH: 30 2/3% of the aggregate investment income (s. 129(4) "non-eligible refundable dividend tax on
  hand") $1,226.26; the dividend refund is the lesser of it and 38 1/3% of the $10,000 taxable dividend ($3,833.33, s.
  129(1)(a)): $1,226.26, so the year's net tax is $779.73, owing on February 28, 2027 (two months: no small business
  deduction this year or last, s. 248(1) "balance-due day" (d)(ii)), and nothing is left in the RDTOH.
- The shares at the death (s. 70(5)(a)): HoldCo's wind-up the day after (docs/model/shares-at-death.md, Wind-up timing
  and estate years) pays its net assets, $73,998.66 − $779.73 = $73,218.93, as a deemed dividend (s. 84(2)) with no
  further refund. All gain: $73,218.93, taxable $36,609.47 (s. 38(a)).
- The final return: the dividend grossed up 15% (s. 82(1)(b)(i)): $11,500 (line 12000); with the gain, taxable income
  $48,109.47 (line 26000). Federal (tax/personal/2026/federal.json): 14% (s. 117(2)(a)) × $48,109.47 = $6,735.33, less
  the basic personal amount's $16,452 × 14% = $2,303.28 (s. 118(1)B(c)) and the dividend tax credit, 9/13 of the $1,500
  gross-up (s. 121(b), line 40425) $1,038.46: $3,393.59. Ontario (ON428; tax/personal/2026/on.json, its dividend tax
  credit Taxation Act, 2007 (Ontario) s. 19.1, its surtax s. 16(1)): 5.05% × $48,109.47 = $2,429.53, less $12,989 ×
  5.05% = $655.94 (line 58040) and 2.9863% × $11,500 = $343.42 (line 61520): $1,430.17; under the surtax's $5,818, past
  the tax reduction's 2 × $300. The health premium: $450 + 25% × ($48,109.47 − $48,000) = $477.37 (under its $600). No
  minimum tax in the year of death (s. 127.55(c)). Total $5,301.13, all the shares' (sharesFinalReturnTax): without the
  gain the $11,500 is under the basic personal amount once the credits are taken.
- The way: the pipeline (the gain on the final return, nothing taxed in the estate) costs $5,301.13; the loss carry-back
  would tax the $73,218.93 as a non-eligible dividend in the estate ($9,676.29 at its graduated rates after the credits,
  below), so the pipeline was cheapest.
- The estate: chequing $40,000 + $10,000 = $50,000 under the primary will (no probate on the first $50,000, Estate
  Administration Tax Act, 1998 s. 2(6.1)); the shares $73,218.93 under the secondary will. After tax: $50,000 +
  $73,218.93 − $5,301.13 = $117,917.80.
