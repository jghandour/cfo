Checked by hand when added (2026-10-30).

Alex (50, Ontario) has two employers, each paying once on 2026-12-15 (EI exempt both): $50,000 from outside the plan and
$10,000 from OpCo, which also pays Alex's $10,000 phone and car as an employee benefit. The benefit is OpCo's, so it's
given with OpCo's pay, not the outside employer's (T4130: the employer giving a benefit deducts on it). Before the fix
the year's benefits went with the pays of the employer paying the most, here the outside one.

Each a yearly pay (P = 1), T4127 2026, the basic personal amounts claimed:
- OpCo's pay, $10,000 + the $10,000 benefit: CPP 5.95% × ($20,000 − $3,500) = $981.75, and the employer's $981.75
  (before, on $10,000: $386.75 each). F5 = $981.75 × 0.01/0.0595 = $165, A = $19,835. Federal 0.14 × $19,835 − $2,303.28
  − 0.14 × $816.75 (the base share, $981.75 × 0.0495/0.0595) − 0.14 × $1,501 = $149.135; Ontario 0.0505 × $19,835 − K1P
  − 0.0505 × $816.75, no health premium under $20,000, less the reduction 2 × $300 − T4. With K1P unrounded, 0.0505 ×
  $12,989 = $655.9445 (the engine's, as T4127's annual factors aren't rounded), T4 = $304.4771, the reduction $295.5229,
  $8.9542, and $149.135 + $8.9542 = $158.0892: withheld $158.09 (before, none). With K1P rounded to $655.94 the same
  steps give $8.9633 and $158.10. Remitted in January: $981.75 × 2 + $158.09 = $2,121.59 (`payrollRemittancesOwing`;
  before $773.50).

- The outside pay, $50,000: CPP $2,766.75; F5 $465, A = $49,535. Federal 0.14 × $49,535 − $2,303.28 − 0.14 × $2,301.75 −
  $210.14 = $4,099.24; Ontario 0.0505 × $49,535 − $655.94 − 0.0505 × $2,301.75 = $1,729.34 and the health premium's cap
  at that income, $600: $2,329.34. Withheld $6,428.57.

- `taxWithheld` $6,428.57 + $158.09 = $6,586.66 (before $8,506.33, the benefit on the larger pay). The return's tax on
  $70,000 doesn't move ($11,391.25), so what's settled with it is $11,391.25 − $6,586.66 = $4,804.59 (`taxSettled`, the
  chequing withdrawal; before $2,884.91). CPP deducted is $3,748.50 either way.

- Net pay deposited: $50,000 − $2,766.75 − $6,428.57 + $10,000 − $981.75 − $158.09 = $49,664.84; chequing closes at
  $44,860.25.

- OpCo: payroll $10,000 + $981.75 = $10,981.75; taxable income $100,000 − $10,981.75 − $10,000 (the benefit,
  deductible) = $79,018.25. Federal 38% $30,026.94 − 10% abatement $7,901.83 − 19% small business deduction $15,013.47 =
  $7,111.64; Ontario 11.5% less its small business deduction, the rate prorated by days for July 1's cut (181 days at
  3.2%, 184 at 2.2%: 2.69589%), $2,130.25; $9,241.89. Cash $100,000 − $8,860.16 net pay − $10,000 = $81,139.84; net
  assets $81,139.84 − $2,121.59 − $9,241.89 = $69,776.36.

- The shares at Alex's death, by the loss carry-back (`sharesWay`): worth OpCo's net assets, $69,776.36, all gain (no
  cost), on the final return, and the estate winds OpCo up in its first year, 2027: the payout a non-eligible dividend
  (no GRIP from small-business income, no RDTOH, no CDA), its capital loss carried back to the final return (s. 164(6)),
  so the final return has no tax on the shares. The estate's tax on the dividend, at graduated rates: grossed up 15%,
  $80,242.81; federal $8,193.22 + 20.5% × ($80,242.81 − $58,523) = $12,645.78 less the dividend tax credit 9.0301% ×
  $80,242.81 = $7,246.01: $5,399.78; Ontario $2,721.50 + 9.15% × ($80,242.81 − $53,891) = $5,132.69 less 2027's credit,
  1.9863% (on.json's change from 2027) × $80,242.81 = $1,593.86: $3,538.82; no surtax. `sharesEstateTax` $8,938.60 (was
  $9,051.19 on $70,301.78 of shares).
