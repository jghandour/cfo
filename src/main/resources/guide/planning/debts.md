---
title: "Debts"
order: 28
---

Household and corporate debts beyond mortgages: lines of credit, portfolio lines of credit (PLOCs), home equity lines of
credit (HELOCs), and loans. Each debt accrues interest at its payment frequency (`interestRate / paymentsPerYear`). Set
`payment` for a fixed scheduled payment that pays down principal until the balance reaches zero; leave `payment` empty
for an interest-only line of credit, PLOC, or HELOC. Closing balances reduce household net worth (or corporate net
assets). Tick `interestDeductible` when the borrowed money was used to earn income from a business or property (ITA s.
20(1)(c)(i)) so the interest paid is claimed as carrying charges on T1 line 22100 (split equally when co-owned) or
deducted from the corporation's business or investment income. Set `securedByPropertyId` for a household HELOC
registered against real property so its balance reduces that property's probate value at death; set `securedByAccountId`
for a PLOC pledged against a non-registered investment account or, for a household debt, a TFSA (ITA s. 146.2(4); other
registered accounts such as RRSPs, RRIFs, LIRAs, LIFs, FHSAs, and RESPs cannot be pledged; securities collateral does
not reduce probate, interest deductibility under s. 20(1)(c)(i) still depends on how the borrowed funds are used, and a
forced margin-call liquidation of a TFSA is a tax-free withdrawal that restores TFSA room the next January 1 rather than
realizing capital gains).

## Fields

- `Debt.type`: `LINE_OF_CREDIT`, `PORTFOLIO_LINE_OF_CREDIT`, `HELOC`, `LOAN`, or `MORTGAGE`.
- `Debt.balance`: the balance owing on the start date (or principal advanced when `advanced` is set).
- `Debt.interestRate`: the fixed annual interest rate (mutually exclusive with `primeSpreadRate`).
- `Debt.primeSpreadRate`: spread added to `assumptions.primeRate` (mutually exclusive with `interestRate`; floored at
  zero).
- `Debt.creditLimit`: optional hard dollar cap on a revolving facility's balance.
- `Debt.maxLtvRate`: maximum borrowing loan-to-value ratio against the pledged account (PLOC) or property (HELOC).
- `Debt.maintenanceLtvRate`: margin-call loan-to-value ratio on a PLOC (defaults to `maxLtvRate`); exceeding it triggers
  a cure from cash first, then forced liquidation of the pledged account.
- `Debt.combinedMaxLtvRate`: combined loan-to-value cap on a HELOC including other debts on the same property (OSFI B-20
  default {source "OSFI Guideline B-20": 80%}).
- `Debt.capitalizeInterest`: when true on a revolving facility, monthly interest capitalizes onto the balance up to
  available credit instead of being paid in cash.
- `Debt.payment`: the scheduled payment per period; empty for interest-only (or blended payment from `amortizationYears`
  on a `MORTGAGE`).
- `Debt.frequency`: how often payments are made (`MONTHLY` by default).
- `Debt.interestDeductible`: whether interest is deductible as carrying charges on T1 line 22100 (ITA s. 20(1)(c)(i)).
- `Debt.securedByPropertyId`: the property the debt is registered against (required for a mortgage; reduces its probate
  value at death); empty for unsecured debt.
- `Debt.borrowedToAcquirePropertyId`: the property acquired with the borrowed money (ITA s. 20(1)(c)(i) use test);
  cannot be set beside `interestDeductible`.
- `Debt.compounding`: interest compounding convention for a mortgage (`SEMI_ANNUAL` default, or `MONTHLY`; Interest Act
  s. 6).
- `Debt.amortizationYears`: amortization period in years for a mortgage; computes the blended payment when `payment` is
  left out.
- `Debt.advanced`: when the principal is advanced; empty, owing before the plan's start.
- `Debt.renewals`: scheduled rate renewals (`date`, `interestRate`) that update the rate and recalculate the amortized
  payment over what remains of the amortization.
- `DebtTerms.Renewal.date`: date the renewal rate takes effect.
- `DebtTerms.Renewal.interestRate`: annual interest rate from the renewal date.
- `Debt.annualPrepayment`: annual lump-sum principal prepayment applied on each schedule anniversary.
- `CorporateDebt.type`: `LINE_OF_CREDIT`, `PORTFOLIO_LINE_OF_CREDIT`, `HELOC`, `LOAN`, or `MORTGAGE`.
- `CorporateDebt.balance`: the balance owing on the start date (or principal advanced when `advanced` is set).
- `CorporateDebt.interestRate`: the fixed annual interest rate (mutually exclusive with `primeSpreadRate`).
- `CorporateDebt.primeSpreadRate`: spread added to `assumptions.primeRate` (mutually exclusive with `interestRate`;
  floored at zero).
- `CorporateDebt.creditLimit`: optional hard dollar cap on a revolving corporate facility's balance.
- `CorporateDebt.maxLtvRate`: maximum borrowing loan-to-value ratio against the pledged corporate account (PLOC) or
  property (HELOC).
- `CorporateDebt.maintenanceLtvRate`: margin-call loan-to-value ratio on a corporate PLOC (defaults to `maxLtvRate`).
- `CorporateDebt.combinedMaxLtvRate`: combined loan-to-value cap on a corporate HELOC (OSFI B-20 default
  {source "OSFI Guideline B-20": 80%}).
- `CorporateDebt.capitalizeInterest`: when true on a revolving corporate facility, monthly interest capitalizes onto the
  balance up to available credit.
- `CorporateDebt.drawOrder`: when set (`BEFORE_INVESTMENTS` or `AFTER_INVESTMENTS`), draws automatically to fund
  corporate shortfalls (cash always goes first); empty, static facility.
- `CorporateDebt.payment`: the scheduled payment per period; empty for interest-only (or blended payment from
  `amortizationYears` on a `MORTGAGE`).
- `CorporateDebt.frequency`: how often payments are made (`MONTHLY` by default).
- `CorporateDebt.interestDeductible`: whether interest is deductible to the corporation (ITA s. 20(1)(c)(i)).
- `CorporateDebt.deductibleFrom`: the income deductible interest comes off (`BUSINESS_INCOME` or `INVESTMENT_INCOME`);
  empty, business income while the corporation's business runs, else investment income.
- `CorporateDebt.compounding`: interest compounding convention for a mortgage (`SEMI_ANNUAL` default, or `MONTHLY`;
  Interest Act s. 6).
- `CorporateDebt.amortizationYears`: amortization period in years for a mortgage.
- `CorporateDebt.advanced`: when the principal is advanced; empty, owing before the plan's start.
- `CorporateDebt.renewals`: scheduled rate renewals (`date`, `interestRate`).
- `CorporateDebt.annualPrepayment`: annual lump-sum principal prepayment applied on each schedule anniversary.
- `CorporateDebt.securedByPropertyId`: corporate real property this debt is registered against (required for
  `MORTGAGE`).
- `CorporateDebt.borrowedToAcquirePropertyId`: corporate rental property acquired with the borrowed money (ITA s.
  20(1)(c)(i) use test; routes interest to the rental's expenses instead of general investment expense).
