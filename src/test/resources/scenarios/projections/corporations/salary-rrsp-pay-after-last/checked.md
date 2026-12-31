Checked by hand (2026-10-31), a pay into an RRSP after the employer's last regular pay of the year. Alex, born January
1, 1976, $20,000 of RRSP room, $12,000 of salary on June 15 (yearly) and $1,000 of salary paid into an RRSP on December
15 (monthly, its first payment), retires and dies December 31, 2026. No inflation, no returns.

- No regular pay of the employer's falls on or after December 15, so the RRSP pay can't be deducted with the next one
  (T4127's F): it's a pay of its own on its own pay day, ordinary remuneration (CPP Regulations s. 2, "ordinary
  remuneration": paid on a pay day in respect of employment in the pay period), so s. 5(2) deducts on it after the basic
  exemption for its pay period, monthly: $291.66 (s. 5(5)(a)(vii)). It isn't carried back to June's pay, which was paid
  six months earlier.
- June 15 (cpp/2026.json, ei/2026.json): CPP (s. 5(2)) ($12,000 − $3,500, the annual exemption, s. 5(5)(a)(x)) × 5.95% =
  $505.75; EI 1.63% × $12,000 = $195.60. Tax: T4127's annual A = $12,000 less the enhanced CPP's $505.75 × 1/5.95 = $85,
  $11,915: federally 14% × $11,915 = $1,668.10 under 14% × $16,452 = $2,303.28, in Ontario 5.05% × $11,915 = $601.71
  under 5.05% × $12,989 = $655.94: none withheld. Chequing takes $11,298.65.
- December 15: CPP ($1,000 − $291.66) × 5.95% = $42.1462, $42.15 to the cent (s. 5(2)); EI 1.63% × $1,000 = $16.30 (pay
  into an RRSP that isn't a group RRSP stays insurable). No tax: all of it goes into the RRSP (F). The RRSP takes what's
  left of the pay, $1,000 − $58.45 = $941.55.
- The return. CPP required ($13,000 − $3,500) × 5.95% = $565.25 ($470.25 base, $95 first additional), the pays deducted
  $547.90, $17.35 less: Schedule 8 Part 3b claims what was deducted, the base part $547.90 × 4.95/5.95 = $455.82
  (credit) and the first additional $92.08 (line 22215). EI required 1.63% × $13,000 = $211.90, deducted the same.
  Income: employment $13,000 and the RRSP's $941.55 deemed received at the death (s. 146(8.8)), less the RRSP deduction
  (the $941.55 contributed, within the $20,000 limit) and the $92.08: $12,907.92. Federal 14% × $12,907.92 = $1,807.11
  under 14% × ($16,452 + $455.82 + $211.90 + $1,501) = $2,606.90; Ontario 5.05% × $12,907.92 = $651.85 under 5.05% ×
  ($12,989 + $455.82 + $211.90) = $689.66; no health premium on $20,000 or less. No tax.
- Chequing: June's $11,298.65 and the RRSP's $941.55 paid out at the death, $12,240.20. Probate: nothing on an estate
  under $50,000.
- Before this change the December pay was deducted with June's (the employer's last earlier pay): CPP on $13,000 less
  the annual exemption, $565.25, all of it on June 15, and $1,000 into the RRSP.

2026-11-01: engine.tables adds PAYROLL_REMUNERATION_RANGES, the Income Tax Regulations' Schedule I the federal
withholding now reads (ss. 102, 106); no figure moves.
