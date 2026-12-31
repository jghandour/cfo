---
title: "Shareholder debts"
order: 10
operations:
  - personal-shareholder-debts
  - personal-shareholder-debts-years
---

A tool only (no page): what a shareholder or a person connected with one (ITA s. 15(2)(b), (2.1), s. 80.4(2)(b), (8):
not dealing at arm's length with, or affiliated with, a shareholder — such as a spouse, child, or family trust deemed an
individual under s. 104(2)) owes their corporation on the start date, by the year each part was lent, what they borrow
after it (an advance with a *date*, in its year, by the end: owed from that day), and the repayments dated from the
start. Left out, *debtor* defaults to an individual who is a shareholder; give *debtor* for a trust (`TRUST`) or a
connected person, and per-advance *connection* where relationships change over time (an advance received while a
shareholder or connected stays under ss. 15(2) and 80.4(2) until repaid even after relationships change, CRA Folio
S3-F1-C2 para. 2.32; one received while arm's length and unaffiliated has zero inclusion, deduction, and interest
benefit while still keeping its place in the FIFO loan balance). Each repayment goes to the oldest advance lent by its
day first (CRA Folio S3-F1-C1 para. 1.81), unless the facts show which advance it's for: give that advance an *id* and
the repayment its *advanceId* (an advance lent by the repayment's day; a series' borrowing may be named, and the
repayment ends it first for the interest benefit, while for the deadline, where the borrowing adds nothing, it goes to
the oldest). It repays that advance first, but only what's still actually owed of it: what a repayment of a series
repaid of it stays owed for the deadline (s. 15(2.6) doesn't except a series' repayment). The rest goes to the others,
the oldest first, deducted where it repays what was income. A repayment that's part of a series may name one too: it
repays nothing for the deadline, but it ends that advance first for the interest benefit. Advances equally old (lent the
same day, or owed at the start from the same year) are repaid the smallest first. None may repay more than was owed that
day. A repayment made as part of a series of loans and repayments (*partOfASeries*: funded by borrowing from the
corporation again, as with a bank loan repaid from a new advance) doesn't count within the window and isn't deducted,
and the borrowing that replaced it (marked too, and dated within the run, before the repayment (a new loan's proceeds
repaying the old, para. 1.85) or on its day or after: a repayment is part of a series only with the loans that make it,
so one without is refused) is, in CRA's view, no new loan (CRA Folio S3-F1-C1 Example 7). The series' borrowings replace
what its repayments repaid, no more and no less: give a borrowing of more, or a repayment re-borrowed only in part, as
two entries, the rest an ordinary advance or repayment. For the deadline CRA takes the debt to run on through both, as
though neither were made (Example 7; para. 1.84 to 1.86). The interest benefit (s. 80.4(2)) has no such rule: it runs on
what's actually owed. The repayment ends the advance it names first, else the oldest, included in income or not; the
borrowing is a debt of its own, never included, so it bears the benefit from its day (before the repayment or after it)
until a later repayment ends it. A dividend, salary or bonus set off against the debt is never part of a series. An
advance must be repaid within a year after the end of the corporation's taxation year (December 31) in which it was lent
(ITA s. 15(2.6)): what's still owed of a subject advance when that window closes, before the start or within the run, is
*included* in income for the year it was lent (s. 15(2)), so repaying it is deducted (s. 20(1)(j)) and it bears no
interest benefit. A repayment dated after the end (with no call) counts only towards a window closing after it: with
none, what's owed at the end of such an advance is included. The rest bears interest at the prescribed rate while it's
owed, a benefit taxed as the borrower's (s. 80.4(2), 15(9)), less the *interest paid* for the year (each payment with
the year it's for) on what isn't included, where paid by 30 days after the year's end (s. 80.4(2)(e)(i)): one later
reduces nothing, and what's paid beyond the year's interest carries to no other year. The *call date* (a death, the
corporation's closing) repays what's still owed that day.

Not covered: partnerships, arm's-length beneficiaries or partners not connected under s. 15(2.1), corporations resident
in Canada, foreign affiliates, non-resident corporations that are not foreign affiliates, and the exceptions for
employees and lenders.

## Fields

- `ShareholderDebtRequest.startDate`: the day the run begins; what is owed on it is given by the advances lent in the
  years before.
- `ShareholderDebtRequest.endDate`: the last day of the run; what is still owed then of a subject advance whose window
  closes after it is income for the year it was lent.
- `ShareholderDebtRequest.callDate`: the day what is still owed is repaid at once (the debtor's death, the corporation's
  closing), on or before the end; empty when the debt runs past the end.
- `ShareholderDebtRequest.debtor`: who owes the debt (individual or trust, and whether a shareholder or connected with
  one); empty defaults to a shareholder individual.
- `ShareholderDebtRequest.Debtor.type`: `INDIVIDUAL`, or `TRUST` deemed an individual under s. 104(2) (default
  `INDIVIDUAL`).
- `ShareholderDebtRequest.Debtor.shareholder`: whether the debtor is a shareholder of the corporation or a related
  corporation (s. 15(2)(a), s. 80.4(2)(a)); defaults to false when `debtor` is given.
- `ShareholderDebtRequest.Debtor.notAtArmsLength`: whether the debtor does not deal at arm's length with a shareholder
  (s. 15(2.1), s. 80.4(8), s. 251(1)); defaults to false.
- `ShareholderDebtRequest.Debtor.affiliated`: whether the debtor is affiliated with a shareholder (s. 15(2.1), s.
  80.4(8), s. 251.1(1)); defaults to false.
- `ShareholderDebtRequest.Advance.year`: the year the advance was lent; its date's where it has one.
- `ShareholderDebtRequest.Advance.date`: the day it was lent, from which it is owed and bears interest where after the
  start; optional where it is owed at the start and the lender's taxation year ends December 31.
- `ShareholderDebtRequest.Advance.connection`: relationship flags when this advance was received (CRA Folio S3-F1-C2
  para. 2.32); empty uses the request's `debtor`.
- `ShareholderDebtRequest.Connection.shareholder`: whether the debtor was a shareholder when this advance was received
  (s. 15(2)(a), s. 80.4(2)(a)).
- `ShareholderDebtRequest.Connection.notAtArmsLength`: whether the debtor did not deal at arm's length with a
  shareholder when this advance was received (s. 15(2.1), s. 80.4(8), s. 251(1)).
- `ShareholderDebtRequest.Connection.affiliated`: whether the debtor was affiliated with a shareholder when this advance
  was received (s. 15(2.1), s. 80.4(8), s. 251.1(1)).
- `ShareholderDebtRequest.Repayment.date`: the day the repayment was made.
- `ShareholderDebtRequest.InterestPaid.year`: the year the interest is for.
- `ShareholderDebtRequest.InterestPaid.date`: the day the interest was paid; it reduces that year's benefit only where
  paid by the 30th day after the year's end (s. 80.4(2)(e)(i)).
