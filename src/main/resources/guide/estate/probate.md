---
title: "Probate"
order: 1
operations:
  - estate-probate
  - estate-probate-years
---

The probate calculator (the `estate-probate` tool and `/api/v1/estate/probate`) works out the tax on an estate by the
deceased's province's rules. In Ontario it's the estate administration tax, paid when the estate certificate is applied
for: {ref tax/estate/on.json:taxRate scale=1000 as=dollars} for each
{ref tax/estate/on.json:valueRoundedUpTo as=dollars} or part of it by which the estate's value is over
{ref tax/estate/on.json:exemptValue as=dollars}, nothing on {ref tax/estate/on.json:exemptValue as=dollars} or less.
List what the person owned at death at its value then, and how each asset passes. The plan's estates include the refund
CRA owes on the final return: it was the deceased's at death, so it's probated too (at a first death the plan pays its
part of the probate with the refund).

Not covered: another province's probate, and the cases a plan never reaches.

- *Primary will*: probated; only these are in the value.
- *Secondary will*: not probated. With dual wills, assets that pass without a certificate (typically private company
  shares) go under it and are left out; the result shows what the second will saves.
- *Outside the estate*: an RRSP, RRIF, TFSA or policy with a named beneficiary (or a TFSA successor holder) and property
  held jointly with right of survivorship.

Real estate outside the deceased's province still passes under its will, but isn't in the value of the estate (Ontario's
return: "Do not include real estate situated outside Ontario"; it's probated where it is): the result shows it on its
own line.

Each asset is listed as Ontario's Estate Information Return lists it, by its kind: *real estate* in the deceased's
province (land and buildings; real estate elsewhere isn't in the estate's value: the API takes a real estate's
`provinceOrState`, where it's situated, a province or territory or a US state by its ISO 3166-2 code such as `CA-BC` or
`US-FL`, left out for the deceased's province), a *bank account* (anywhere in the world; its balance at death; a
brokerage account's cash goes with the brokerage account), an *investment* (shares, bonds, funds, GICs, a brokerage
account, a partnership interest), a *vehicle or vessel* (cars, boats, trailers, wherever they are), or an *other asset*
(shares of a private corporation, loans and mortgages owed to the deceased, household contents, art, insurance payable
to the estate). Enter its whole value at death and the *share owned* by the deceased (left blank, all of it): less than
all where it was held with someone else without a right of survivorship (one held with survivorship passes to them,
outside the estate).

A real estate's *encumbrances* (a mortgage, lien or line of credit registered against the deceased's interest, what was
owing on it at death) come off the value of the estate, even past the property's own value; a debt against anything else
(a car loan) and other debts don't reduce it. The *deposit paid* with the application for the estate certificate counts
toward the tax: the return shows what's left to pay, or the refund. The API also takes the dates: `probateApplied`, when
the application is made (the tax is paid then, as the deposit), and `probateGranted`, when probate is granted (in
Ontario, when the estate certificate is issued: the return is due 180 days after it, a holiday or a weekend, when the
Ministry of Finance is closed, moving it to the next day it's open). The results show the return's Section I line by
line, from the primary will's assets: each kind's total (lines 1 to 5), the value of the estate (line 6), rounded up to
the nearest {ref tax/estate/on.json:valueRoundedUpTo as=dollars} (line 7), the tax (lines 9 and 10), the deposit
(line 11) and the tax owing or refunded (line 12). The form asks for dollars only; the tax here is on the value to the
cent, as the Act has it, so an estate a few cents over {ref tax/estate/on.json:exemptValue as=dollars} owes
{ref tax/estate/on.json:taxRate scale=1000 as=dollars} for the {ref tax/estate/on.json:valueRoundedUpTo as=dollars}
part. Income tax on the final return is separate: see [Personal tax](../personal/personal-tax.md).

## Fields

- `ProbateCalculator.ProbateRequest.province`: The province whose estate administration tax (probate) applies; left out,
  the default province.
- `ProbateCalculator.ProbateRequest.probateApplied`: The day probate is applied for (in Ontario, the application for the
  estate certificate). Left out, the tax isn't dated.
- `ProbateCalculator.ProbateRequest.probateGranted`: The day probate is granted (in Ontario, the day the estate
  certificate is issued, the return's Section A). Left out, the return's due date isn't worked.
- `ProbateCalculator.ProbateRequest.BankAccount.balance`: The account's balance at death, wherever held; a debt against
  it doesn't reduce it.
- `ProbateCalculator.ProbateRequest.BankAccount.ownerShare`: The deceased's share of the account at death, the rest
  another's with no right of survivorship. Left out, all of it.
- `ProbateCalculator.ProbateRequest.BankAccount.passesBy`: How the account passes: under the primary will, a secondary
  will, or outside the estate (by survivorship or a named beneficiary). Left out, the primary will.
- `ProbateCalculator.ProbateRequest.Investment.fairMarketValue`: The value at death of the securities, funds, GICs,
  brokerage account (its cash included) or partnership interest.
- `ProbateCalculator.ProbateRequest.Investment.ownerShare`: The deceased's share of the investment at death, the rest
  another's with no right of survivorship. Left out, all of it.
- `ProbateCalculator.ProbateRequest.Investment.passesBy`: How the investment passes: under the primary will, a secondary
  will, or outside the estate. Left out, the primary will.
- `ProbateCalculator.ProbateRequest.OtherAsset.fairMarketValue`: The asset's fair market value at death.
- `ProbateCalculator.ProbateRequest.OtherAsset.ownerShare`: The deceased's share of the asset at death, the rest
  another's with no right of survivorship. Left out, all of it.
- `ProbateCalculator.ProbateRequest.OtherAsset.passesBy`: How the asset passes: under the primary will, a secondary
  will, or outside the estate. Left out, the primary will.
- `ProbateCalculator.ProbateRequest.RealEstate.encumbrances`: What was owing at death on charges registered against the
  deceased's interest (mortgages, liens); only real estate's encumbrances come off the value of the estate.
- `ProbateCalculator.ProbateRequest.RealEstate.fairMarketValue`: The real estate's fair market value at death.
- `ProbateCalculator.ProbateRequest.RealEstate.ownerShare`: The deceased's share of the real estate at death, the rest
  another's with no right of survivorship. Left out, all of it.
- `ProbateCalculator.ProbateRequest.RealEstate.passesBy`: How the real estate passes: under the primary will, a
  secondary will, or outside the estate. Left out, the primary will.
- `ProbateCalculator.ProbateRequest.RealEstate.provinceOrState`: Where the real estate is situated, a province or
  territory or a US state (its ISO 3166-2 code); real estate outside the province isn't in the value of the estate. Left
  out, in the estate's province.
- `ProbateCalculator.ProbateRequest.VehicleOrVessel.fairMarketValue`: The fair market value at death of the car, boat,
  motorcycle or trailer, wherever situated.
- `ProbateCalculator.ProbateRequest.VehicleOrVessel.ownerShare`: The deceased's share of the vehicle or vessel at death,
  the rest another's with no right of survivorship. Left out, all of it.
- `ProbateCalculator.ProbateRequest.VehicleOrVessel.passesBy`: How the vehicle or vessel passes: under the primary will,
  a secondary will, or outside the estate. Left out, the primary will.
