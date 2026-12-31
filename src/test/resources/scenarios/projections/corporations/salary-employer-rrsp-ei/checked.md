Checked by hand (2026-11-01), pay into a group RRSP is pensionable but not insurable (docs/model/payroll.md), below the
year's maximums so it shows: salary-employer-rrsp at $40,000 of salary and $5,000 into the group RRSP.

Alex, born January 1, 1976, $20,000 of RRSP room, is paid $40,000 and $5,000 into the employer's group RRSP on December
15, 2026, and dies December 31, 2026. No inflation, no returns.

- Payroll (`cpp/2026.json`, `ei/2026.json`): CPP on the $45,000: 5.95% × ($45,000 − $3,500) = $2,469.25 ($2,054.25 base,
  $415 first additional); EI on the $40,000 salary alone, 1.63% × $40,000 = $652 (on $45,000 it would be $733.50).
  $3,121.25.
- The return (`tax/personal/2026/`): $40,000 + $5,000 + the group RRSP's $5,000 taxed at death = $50,000, less the
  $5,000 RRSP deduction and the enhanced CPP $415: $44,585. Federal 14% × $44,585 = $6,241.90, less 14% × ($16,452 +
  $2,054.25 + $652 + $1,501) = $2,892.30: $3,349.60. Ontario 5.05% × $44,585 = $2,251.54, less 5.05% × ($12,989 +
  $2,054.25 + $652) = $792.61, $1,458.93, less LIFT: $875 less 5% × ($44,585 − $32,500) = $604.25, $270.75 (under 5.05%
  of the $45,000 of employment income): $1,188.18; the health premium $450. Total $4,987.78.
- Chequing: $40,000 − $3,121.25 − the $4,306.04 withheld (the payroll calculator's, its model checks it) = $32,572.71,
  then the group RRSP's $5,000 paid out at death and $681.74 settled ($4,987.78 − $4,306.04): $36,890.97. The will's
  $32,572.71 is under $50,000: no probate.
