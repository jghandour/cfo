# Probate (estate administration tax)

## Scope

- Not covered: docs/model/README.md, Scope (another province's probate, pre-2020 applications, subsequently-discovered
  property, and probate in another jurisdiction on real estate situated outside the deceased's province).

## Sources

- Estate Administration Tax Act, 1998, ss. 1(1), 2, 3, 4.1; O. Reg. 310/14; Estates Act s. 32; Legislation Act, 2006 ss.
  88, 89 (stored in `src/test/resources/law/`).
- Ontario's Estate Information Return, 9955E (2022/02), and its guide, 9955E_Guide (2019/12) (stored in
  `src/test/resources/forms/`); the response's Ontario return is Section I.
- Reference data: `reference/tax/estate/on.json`.

## How it works

- Ontario's estate administration tax applies to the value of the estate governed by the probated will: what the
  deceased owned at death, less every real property's encumbrances (s. 1(1): an underwater property's excess reduces the
  rest; personal-property debts and other debts do not), at $15 for each $1,000 or part of $1,000 over $50,000 (s.
  2(6.1)).
- Under dual wills, property governed by the secondary will (private company shares) needs no certificate and is not
  probated (Granovsky Estate v. Ontario, 1998). Property with a named beneficiary or a right of survivorship passes
  outside the estate. The calculator also reports what a single will would have cost and what dual wills save.
- `deposit` is the amount paid with the application (line 11); line 12 is the tax less the deposit (negative for a
  refund).
- The request's `probateApplied` (`ProbateRequest`) dates the deposit: the response's `deposited` (`Probate`) is that
  day, the tax paid with the application and applied on issuance (s. 3(1), (2), (5)). The request's `probateGranted`
  (Section A) dates the Estate Information Return: the Ontario return's `returnDue` (`OntarioEstateInformationReturn`,
  `provincial.returnDue`) is 180 days after issuance (O. Reg. 310/14 s. 3(1) 2), extended past Ontario holidays and the
  days the Ministry of Finance is closed (`ministryClosedOn` in `tax/estate/on.json`, Legislation Act, 2006 s. 89(1),
  (2); docs/model/conventions.md, Dates and the calendar). The request's names are any province's (probate applied for,
  and granted); in Ontario the grant is the estate certificate's issuance.

## Readings

- The value of the estate is "the value which is required to be disclosed under section 32 of the Estates Act" (s.
  1(1)), which asks for all property belonging to the deceased at death wherever situated (s. 32(1)), or only the part
  covered by a limited grant (s. 32(3)). Ontario's certificate does not reach real estate situated outside Ontario,
  which the Estate Information Return excludes (9955E_Guide, Section D). It still passes under the will: left out of the
  value of the estate, never outside the estate (`realEstateOutsideProvince`, beside `outsideEstateValue`).
- An encumbrance comes off only on real property, only for the portion registered against the deceased's interest (half
  a $50,000 mortgage on a half-owned property; none for one registered solely against a co-owner's interest), and at the
  balance owing at death (9955E_Guide, Section D).
- Under dual wills, secondary-will property requires no estate certificate and is excluded from the probated estate
  (Granovsky Estate v. Ontario, 1998).

## Conventions

- Real estate's `provinceOrState` (ISO 3166-2 province, territory, or US state; default the estate's province) decides
  whether the province's certificate reaches it (`ProvincialProbate.reaches`). Naming another place applies none of its
  rules; real estate outside Ontario passing under a will is reported in `realEstateOutsideProvince` at its net value,
  and real estate passing outside the estate goes in `outsideEstateValue`.
- Assets are listed by return section (`REAL_ESTATE`, `BANK_ACCOUNT`, `INVESTMENT`, `VEHICLE_OR_VESSEL`, `OTHER`:
  Sections D to H), each at whole value at death (`balance` for a bank account, `fairMarketValue` otherwise) and the
  deceased's `ownerShare`, plus `encumbrances` and how it passes. The response writes the return from Section I's line 1
  on; the secondary will's value, outside-estate value, real estate outside the province, single-will tax, and dual-will
  savings are planner figures beside the return.
- Planner's convention (the owner's choice): in the projection, probate is applied for `probateAppliedDaysAfterDeath`
  after death (0 to 365; default 1, falling on January 1 in the estate's first taxation year, matching the wind-up
  default) and granted `probateGrantedDaysAfterApplication` after application (0 to 730; default 0, same day). Setting
  `probateAppliedDaysAfterDeath` to 0 pays probate on December 31. At a first death, what the final return's refund adds
  is paid with the refund or with the deposit if later; the last death's probate is reported, not paid. The estate's row
  holds the calculator's result whole (`Estate.probate`: its tax, the day it's deposited, the province's return of the
  estate and when it's due).

## Rounding

- Standard half-up cent rounding and form-line rules: docs/model/conventions.md, A form's precision.
- The tax is $15 for each $1,000 "or part thereof" over $50,000 (s. 2(6.1)): the excess is rounded up to the next
  $1,000.
- Section I asks for "Dollars only": lines 1 to 5 are rounded to the nearest dollar, half up, and line 6 is their sum as
  written. Because neither Act rounds the value of the estate (Estates Act s. 32(1)), the engine computes the tax from
  the exact cent value: line 7 rounds `valueOfEstate` (at the cent) up to the next $1,000, so an estate of $50,000.01
  owes $15 even though line 6 shows $50,000. Line 6 can differ from `valueOfEstate` by a dollar or two.
- Assets are taken at the cent (a single cent can cross a $1,000 tier). `deposit` (line 11) is a dollar line: cents
  entered on it are rounded to the dollar, half up, and the response warns `AMOUNT_TAKEN_AT_FORM_PRECISION` with the
  field's path (raised when the amount typed differs from the one taken: `FormMoneyDeserializer.java:95-102`,
  `AmountsTaken.java:20`).

## Indexing and years

- Neither the $50,000 exemption nor the $15 rate is indexed; they apply to applications on or after January 1, 2020 (s.
  2(2)(b), 2(6.1)), and the calculator takes no year.

## In the projection

- `ProbateRequests.forEstate` (called by `Estates.probate`) builds each death's request from the deceased's share of
  every account (chequing/savings as `BANK_ACCOUNT`, corporate shareholder loans as `OTHER`, others as `INVESTMENT`;
  overdrawn accounts at nil since debts do not reduce the estate, s. 1(1)), every real property (with its
  `provinceOrState` and, at the owner's share, the balance of the debts secured by it as its encumbrance), private
  company shares, and CRA/provincial tax refunds owed to the deceased (`OTHER` under the primary will). Promissory notes
  for direct spousal prescribed-rate loans (like trust loans) are not modelled as separate estate assets for probate.
- Real estate situated outside the deceased's province stays under its will in the estate's figures (`primaryWill`) but
  is excluded from the probated value. The grant's dates and payment timing follow Conventions above.

## Verification

- Verified against Ontario.ca's published example (`src/test/resources/published/probate/`,
  `ProbatePublishedExamplesTest`), pure-JUnit branch/boundary/validation tests (`ProbateCalculatorTest`, verified with
  JaCoCo branch coverage >= 95% and PIT mutation testing), and outside-in form-line and statute manifests
  (`tools/citations/manifests/`). Exclusions live in `src/main/resources/scope/estate-probate.json`.
- Worked examples (`ProbateWorkedExamplesTest`), each a whole case worked by hand from the law: real estate situated
  outside the province, and a return's due day carried past a holiday and past a weekend and Labour Day.
- Validator refusals are tested in `ProbateCalculatorTest`; the endpoint keeps its JSON-reader `invalid-*` scenarios
  (for the reader's refusals and the 400 error-response shape) and its wire contract (`wire-contract`: every kind of
  asset and a refund; `wire-contract-dated`: the deposit's day and the return's due day; `wire-contract-warnings`: a
  deposit typed in cents, taken in dollars by the reader with its warning).
