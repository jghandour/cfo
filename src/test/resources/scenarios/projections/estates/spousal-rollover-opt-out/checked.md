Checked by hand when added (2026-12-02), worked from the Act before the engine ran: electing out of the spousal rollover
property by property on first death (ITA ss. 70(5), 70(6), 70(6.2); ss. 38(a), 117(2), 118(1), 118(11), 248(1)
"balance-due day" (d)(i); Taxation Act, 2007 ss. 6(1), 9(1), 9(3), 16(1); Estate Administration Tax Act, 1998 ss. 1(1),
2(6.1); `tax/personal/2026/federal.json`, `tax/personal/2026/on.json`, `tax/estate/on.json`).

Alex and Sam (both born January 1, 1966, spouses, retired, Ontario, no inflation, no other income or expenses) hold
three appreciated capital assets owned by Alex and `$50,000` in Sam's non-interest-bearing chequing:

- `investments` (`NON_REGISTERED`, its summary holdings' `electedOutOfSpousalRolloverShare: 1`): `$100,000` at `$40,000`
  cost, growing 10% unrealized per year.
- `rolled` (`NON_REGISTERED`, default rollover): `$50,000` at `$30,000` cost, flat.
- `cottage` (`COTTAGE`, `electOutOfSpousalRollover: true`, not principal residence): `$400,000` at `$300,000` cost,
  growing 10% per year.

Alex dies December 31, 2026 (age 60); Sam dies December 31, 2027 (age 61).

## 2026 — Alex's death

- **Growth**: `investments` reaches `$110,000.00` (cost `$40,000`), `rolled` stays `$50,000.00` (cost `$30,000`),
  `cottage` reaches `$440,000.00` (cost `$300,000`).
- **Dispositions at death**:
  - `investments`: under s. 70(6.2), legal representative elects s. 70(5) instead of s. 70(6). Deemed proceeds
    `$110,000.00` less `$40,000.00` ACB = `$70,000.00` capital gain (`gainAtDeath = $70,000.00`, `rolledOverAtDeath =
    $0.00`, `sharesGainOrLoss = $70,000.00`). Sam acquires it at fair market value `$110,000.00` (s. 70(5)(b)).
  - `rolled`: no election; s. 70(6)(d)(ii) rolls over to Sam at `$30,000.00` ACB (`gainAtDeath = $0.00`,
    `rolledOverAtDeath = $50,000.00`). Sam acquires it at `$30,000.00`.
  - `cottage`: no principal residence years designated (s. 54); s. 70(6.2) elects s. 70(5). Deemed proceeds
    `$440,000.00` less `$300,000.00` ACB = `$140,000.00` capital gain (`realEstateGainOrLoss = $140,000.00`,
    `estates[0].realEstateGain = $140,000.00`). Sam acquires it at fair market value `$440,000.00` (s. 70(5)(b)).
- **Alex's 2026 final return**:
  - Total capital gains `$70,000 + $140,000 = $210,000.00`; taxable capital gains (s. 38(a), 50%) `$105,000.00`
    (`totalIncome`, `netIncome`, `taxableIncome`). No AMT in year of death. Sam's 2026 net income is `$0.00`, so Alex
    claims the full spouse amount (`$16,452` federal, `$11,029` Ontario).
  - Federal: `14% × $58,523 = $8,193.22` + `20.5% × ($105,000 − $58,523) = $9,527.79` = `$17,721.01`, less
    non-refundable credits `14% × ($16,452 + $16,452) = $4,606.56` (no s. 118(11) top-up since
    `$4,606.56 < $8,193.22`) = **`$13,114.45`**.
  - Ontario: `5.05% × $53,891 = $2,721.50` + `9.15% × ($105,000 − $53,891) = $4,676.47` = `$7,397.97`, less credits
    `5.05% × ($12,989 + $11,029) = $1,212.91` = `$6,185.06`; surtax `20% × ($6,185.06 − $5,818) = $73.41` ->
    `$6,258.47`; plus health premium `$750.00` = **`$7,008.47`**.
  - **Alex's 2026 total tax**: `$13,114.45 + $7,008.47` = **`$20,122.92`** (`personalTax`), owed at Dec 31 and settled
    on June 30, 2027 (6 months after death, s. 248(1) "balance-due day" (d)(i)).
- **Alex's probate**: primary-will estate `$110,000 + $50,000 + $440,000 = $600,000.00`; Ontario Estate Administration
  Tax `$15 × ($600,000 − $50,000) / $1,000 = $8,250.00` (deposited/paid in 2027 from Sam's chequing).

## 2027 — Sam's death (no double taxation of stepped-up gains)

- **Growth**: `investments` grows 10% to `$121,000.00` (stepped-up ACB `$110,000.00`); `rolled` stays `$50,000.00` (ACB
  `$30,000.00`); `cottage` grows 10% to `$484,000.00` (stepped-up ACB `$440,000.00`).
- **Settled from chequing**: Alex's 2026 probate `$8,250.00` and final-return tax `$20,122.92` (`taxSettled`, no
  shortfall).
- **Dispositions on Sam's death (s. 70(5), last death)**:
  - `investments`: `$121,000 − $110,000 = $11,000.00` gain (post-2026 growth alone; the `$70,000` taxed on Alex's death
    is not taxed again).
  - `rolled`: `$50,000 − $30,000 = $20,000.00` gain (deferred from Alex's death).
  - Account gains total (`sharesGainOrLoss`): `$11,000 + $20,000` = **`$31,000.00`**.
  - `cottage`: `$484,000 − $440,000` = **`$44,000.00`** gain (`realEstateGainOrLoss`, `estates[1].realEstateGain`; the
    `$140,000` taxed on Alex's death is not taxed again).
- **Sam's 2027 final return**:
  - Total capital gains `$31,000 + $44,000 = $75,000.00`; taxable capital gains (50%) = **`$37,500.00`**.
  - Federal (2026 tables, nil inflation): `14% × $37,500 = $5,250.00` less `14% × $16,452 = $2,303.28` =
    **`$2,946.72`**.
  - Ontario: `5.05% × $37,500 = $1,893.75` less `5.05% × $12,989 = $655.94` = **`$1,237.81`** (below `$5,818` surtax
    threshold); plus health premium `$300 + 6% × ($37,500 − $36,000) = $390.00` = **`$1,627.81`**.
  - **Sam's 2027 total tax**: `$2,946.72 + $1,627.81` = **`$4,574.53`**. Sam also receives the survivor Allowance
    (`$10,388.16`, deducted in full on line 25000 so `taxableIncome` stays `$37,500.00`) and sales tax credits
    (`$411.50`), leaving `chequing` closing at `$32,426.74`, `estates[1].probate = $9,570.00`, and `afterTaxEstate =
    $673,282.21`.
