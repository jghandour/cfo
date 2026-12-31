# Land transfer tax

## Scope

- Covered: provincial land transfer tax on a conveyance of land and first-time homebuyer refunds, by province strategy
  (`ProvincialLandTransferTax`), with Ontario's rules and Toronto Municipal Land Transfer Tax implemented.
- Not covered: `src/main/resources/scope/real-property-land-transfer-tax.json` and docs/model/README.md, Scope
  (Non-Resident Speculation Tax under s. 2(2.1) and Toronto's Municipal Non-Resident Speculation Tax, municipal land
  transfer taxes other than Toronto's, pre-2017 provincial conveyances and pre-March-1-2017 Toronto conveyances,
  mixed-use apportionment under s. 2(2) / § 760-11, statutory replacement land, leasehold reductions, and leases of 50
  years or less).

## Sources

- Ontario Land Transfer Tax Act, R.S.O. 1990, c. L.6, ss. 1, 2(1), 9.2
  (`src/test/resources/law/on-land-transfer-tax-act-2026-11-30.txt`).
- City of Toronto Municipal Code Chapter 760, §§ 760-9.1, 760-9.2, 760-10, 760-60
  (`src/test/resources/law/toronto-municipal-code-ch-760-2023-09-06.txt`), and City of Toronto By-law 132-2026 (luxury
  residential rates effective April 1, 2026).

## How it works

- **Ontario Land Transfer Tax** (`OntarioLandTransferTax`, conveyances on or after January 1, 2017): marginal brackets
  under Land Transfer Tax Act s. 2(1)(a), the additional 0.5% over $2,000,000 on land containing 1 or 2 single family
  residences under s. 2(1)(b), and the first-time homebuyer refund up to $4,000 prorated by qualifying purchasers'
  ownership share under s. 9.2(2), (2.1)(b), and (3).
- **Toronto Municipal Land Transfer Tax**: when `toronto` is true on `OntarioPurchase` (conveyances on or after March 1,
  2017), calculates Toronto Municipal Code Chapter 760 harmonized residential and non-residential brackets (§ 760-9.1),
  graduated luxury residential tiers over $3,000,000 effective January 1, 2024 (§ 760-9.2) and raised effective April 1,
  2026 (By-law 132-2026), the $72 minimum net municipal tax payable (§ 760-10), and the first-time purchaser rebate up
  to $4,475 prorated by qualifying purchasers' share (§ 760-60 C(2), D).

## Rounding

- Each bracket slice's tax and the prorated refund are rounded to cents, half up.

## In the projection

- Dated real-property purchases (`RealPropertySales`) call `LandTransferTaxCalculator` (including Toronto Municipal Land
  Transfer Tax when `toronto` is true), add the net tax to the property's ACB, and fund it alongside closing costs
  (docs/model/real-property.md, In the projection).

## Verification

- Meets docs/model/README.md, How each calculator is verified: verified via JaCoCo branch coverage (98.3%, 59/60
  branches) and PIT mutation testing (89% kill / 89% test strength, 0 uncovered) in Spring-free
  `LandTransferTaxCalculatorTest` (wired by `LandTransferTaxTestUtils`), which also tests validator refusals. No case
  was hand-checked through the endpoint: its regressions are its wire contract
  (`scenarios/land-transfer-tax/wire-contract`) and one `invalid-*` scenario for the 400 error-response shape.
