Checked by hand when added (2026-12-08), worked from the Act before the engine ran: electing part of one security's
units out of the spousal rollover and none of another's, held alone and held jointly (ITA ss. 70(5), 70(6), 70(6.2),
47(1), 248(1) "property", 38(a), 117(2), 118(1); Taxation Act, 2007 ss. 6(1), 9(1), 9(3), 16(1); Estate Administration
Tax Act, 1998 s. 2(6.1); `tax/personal/2026/federal.json`, `tax/personal/2026/on.json`, `tax/estate/on.json`).

Alex and Sam (both born January 1, 1975, spouses, retired, Ontario, no inflation, no other income or expenses): Sam has
`$50,000` in a non-interest-bearing chequing account. Their holdings are listed, flat, with no yields:

- Alex's `investments` (`NON_REGISTERED`):
  - `xeqt` (XEQT): `$300,000` at `$50,000` cost, `electedOutOfSpousalRolloverShare: 0.4`.
  - `zag` (ZAG): `$100,000` at `$60,000` cost, no election.
- `joint` (`NON_REGISTERED`, Alex and Sam half each): `vfv` (VFV), `$100,000` at `$60,000` cost (`$30,000` each),
  `electedOutOfSpousalRolloverShare: 0.5`.

Alex dies December 31, 2026 (age 51); Sam dies December 31, 2027 (age 52). Neither is old enough for the Allowance or
OAS.

## 2026: Alex's death

- **Dispositions at death** (`investments` passes to Sam by Alex's will, Alex's half of `joint` by survivorship):
  - `xeqt`: each unit is a property (s. 248(1) "property" (a): a share, or a unit's right), and s. 70(6.2) elects "any
    property", so the legal representative elects 40% of the units. Alex's XEQT units are identical, one average cost
    (s. 47(1)): `$50,000` over all of them. The elected units are deemed sold at their value (s. 70(5)(a)):
    `40% × $300,000 = $120,000.00` proceeds less `40% × $50,000 = $20,000.00` cost = `$100,000.00` gain; Sam acquires
    them at `$120,000.00` (s. 70(5)(b)). The other 60% roll over (s. 70(6)(d)): proceeds `$30,000.00`, their cost, no
    gain, and Sam acquires them at `$30,000.00` (s. 70(6)(b)). Sam's XEQT then costs `$150,000.00`.
  - `zag`: no election; it rolls over at `$60,000.00` (s. 70(6)), no gain.
  - `investments`: `gainAtDeath = $100,000.00`; `rolledOverAtDeath = 60% × $300,000 + $100,000 = $280,000.00`; its
    adjusted cost base after the death `$150,000 + $60,000 = $210,000.00`.
  - `vfv`: the property of Alex's is Alex's half, `$50,000` at `$30,000`; half of it elected: `$25,000.00` proceeds less
    `$15,000.00` cost = `$10,000.00` gain, the other half rolled over at `$15,000.00`. Sam's own half is no property of
    the deceased and stays at its `$30,000.00`. `joint`: `gainAtDeath = $10,000.00`;
    `rolledOverAtDeath = 50% × $50,000 = $25,000.00`; adjusted cost base `$30,000 + $25,000 + $15,000 = $70,000.00`.
- **Alex's 2026 final return**:
  - Capital gains `$100,000 + $10,000 = $110,000.00` (`sharesGainOrLoss`); taxable capital gains (s. 38(a), 50%)
    `$55,000.00` (`totalIncome`, `netIncome`, `taxableIncome`). No minimum tax in the year of death. Sam's 2026 net
    income is nil, so Alex claims the full spouse amount.
  - Federal: `14% × $55,000 = $7,700.00` less `14% × ($16,452 + $16,452) = $4,606.56` = **`$3,093.44`** (no s. 118(11)
    top-up: the credits' `$4,606.56` are below the first bracket's tax).
  - Ontario: `5.05% × $53,891 = $2,721.50` + `9.15% × ($55,000 − $53,891) = $101.47` = `$2,822.97`, less
    `5.05% × ($12,989 + $11,029) = $1,212.91` = `$1,610.06`, under the surtax's `$5,818` and over the tax reduction's
    `2 × $300 = $600` (no reduction); health premium on `$55,000`: `$450 + 25% × $7,000`, capped at **`$600.00`**;
    Ontario **`$2,210.06`**.
  - **Alex's 2026 total tax**: `$3,093.44 + $2,210.06` = **`$5,303.50`**, settled June 30, 2027 (s. 248(1) "balance-due
    day" (d)(i)).
- **Alex's probate**: the will's estate `$300,000 + $100,000 = $400,000.00` (Alex's half of `joint`, `$50,000`, passes
  outside it); Estate Administration Tax `$15 × ($400,000 − $50,000) / $1,000 = $5,250.00`, paid in 2027 from Sam's
  chequing.

## 2027: Sam's death

- **Settled from chequing**: Alex's probate `$5,250.00` and final-return tax `$5,303.50`.
- **Dispositions on Sam's death** (no spouse: s. 70(5)):
  - `xeqt`: `$300,000 − $150,000 = $150,000.00` gain: the units Alex elected were taxed at Alex's death and step up to
    their value, so only those that rolled over carry Alex's gain, `60% × $250,000 = $150,000`. Over both deaths XEQT's
    gain is `$100,000 + $150,000 = $250,000`, all of it once.
  - `zag`: `$100,000 − $60,000 = $40,000.00` gain.
  - `vfv`: `$100,000 − $70,000 = $30,000.00` gain: Sam's own half's `$20,000` and the `$10,000` of Alex's half that
    rolled over; with Alex's `$10,000`, VFV's `$40,000` is taxed once.
  - Account gains (`sharesGainOrLoss`) **`$220,000.00`**; taxable capital gains **`$110,000.00`**.
- **Sam's 2027 final return** (2026's tables, nil inflation):
  - Federal: `14% × $58,523 = $8,193.22` + `20.5% × ($110,000 − $58,523) = $10,552.79` = `$18,746.01`, less
    `14% × $16,452 = $2,303.28` = **`$16,442.73`**.
  - Ontario: `5.05% × $53,891 = $2,721.4955` + `9.15% × ($107,785 − $53,891) = $4,931.301` +
    `11.16% × ($110,000 − $107,785) = $247.194` = `$7,899.99`, less `5.05% × $12,989 = $655.94` = `$7,244.05`; surtax
    `20% × ($7,244.05 − $5,818) = $285.21` (under the second tier's `$7,446`) → `$7,529.26`; health premium on
    `$110,000`: `$600 + 25% × $38,000`, capped at `$750.00`; Ontario **`$8,279.26`**.
  - **Sam's 2027 total tax**: `$16,442.73 + $8,279.26` = **`$24,721.99`**.
- The sales tax credits Sam receives in 2027 (`$411.50`) are the credit calculators' own, checked by their models, not
  worked here; what follows from them was worked after the engine ran, from them. With them chequing holds
  `$50,000 − $5,250 − $5,303.50 + $411.50 = $39,858.00` at Sam's death, the will's estate
  `$300,000 + $100,000 + $100,000 + $39,858 = $539,858.00` (`joint` Sam's alone now) and its tax `$15 × 490 = $7,350.00`
  (the `$489,858` over `$50,000` taken to the next `$1,000`); Sam's final-return tax leaves chequing at `$15,136.01`.

Corrected after the engine ran (2026-12-08): the first working left out Ontario's second bracket on Alex's `$55,000` and
its third on Sam's `$110,000`; the elections' figures (each account's gain, rollover and cost base, both returns'
capital gains) and the federal tax agreed with the engine as worked.
