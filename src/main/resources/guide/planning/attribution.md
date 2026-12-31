---
title: "Property transferred to a corporation (corporate attribution)"
order: 20
---

When you transfer property to a corporation (investments, or your shares of another company in a reorganization) and one
of the main purposes is to benefit your spouse or children under 18 who hold its shares, the corporate attribution rule
(ITA s. 74.4) taxes you each year on interest you never receive: CRA's prescribed rate
({ref tax/prescribed-rates.json:rates[83].rate as=percent} in 2026; a later year keeps the latest) on the property's
value when transferred, for each part of the year your spouse, or a child under 18, holds {source "ITA s. 74.4(2)": 10%}
or more of a class. Taxable dividends it pays you on the shares you received reduce it (grossed up; one declared on
another class you hold doesn't), as do dividends to them taxed as split income.

List each transfer under *Property transfers (ITA s. 74.4)* (under *Advanced* on the corporation's *Shares & dividends*
tab): date, transferor, class, shares received, fair market value, and other consideration (cash reduces the amount).
Whether the purpose test is met is a question of fact for your accountant. It doesn't apply while the corporation is a
*Small business corporation* (essentially all its assets used in an active business in Canada), so an operating company
usually isn't caught and a holding company of investments is. The results show the interest deemed to each person, taxed
as interest (line 12100). The plan doesn't redeem the shares you received for a transfer (only a freeze redeems), so the
amount stays its value less what you received besides shares.

A loan to the corporation (your shareholder loan account) is caught the same way when one of its main purposes is to
benefit them: tick *s. 74.4(2) benefit purpose* on the shareholder loan account (on the *Accounts & debts* tab). The
interest is then on what the corporation owes you each day: what it owed at the start of the year and each of its
expenses you paid for it (reimbursed through the account), from the day after you paid it, less each repayment from the
day after it's made; the loan bears no interest and you receive no shares for it, so nothing reduces it but their split
income.

## Fields

- `Corporation.Transfer.shareClassId`: the class of shares received for the property.
- `Corporation.Transfer.shares`: the number of shares received.
- `Corporation.Transfer.date`: the day of the transfer.
- `Corporation.Transfer.value`: the fair market value of the property transferred.
- `Corporation.Transfer.otherConsideration`: such as cash, at its fair market value at the transfer; it reduces the
  outstanding amount.
