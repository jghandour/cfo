---
title: "Unincorporated businesses"
order: 29
---

A taxpayer's own unincorporated business (sole proprietorship, Form T2125, ITA s. 9) in the projection. Each business
runs on a calendar fiscal period (ITA s. 249.1(1)(b)), stopping at its end date or the owner's death, whichever comes
first.

### Business income and running costs

*Business income* is the yearly income before the listed running costs and household expense shares, in start-date
dollars; it accrues daily and deposits at month end into *To account* (left empty: the household cash-flow account) with
no source withholding, no spousal attribution (IT-511R para. 5), and no TOSI. *Running costs* accrue daily and pay at
month end from the owner's funding chain (or pay on their scheduled dates when `frequency` is set, required for
`CONVENTION`); meals and entertainment deduct at the ITA s. 67.1 share (line 8523), up to two `CONVENTION` events per
business per calendar year deduct on line 9270 (ITA s. 20(10); meal portions under s. 67.1(3) are entered separately),
and other deductible costs on line 9270. Employer-only categories (private health services plans, staff events, remote
work sites) and investment-income deductions are not allowed on a sole proprietorship.

### Business part of household expenses

A household expense in the budget can carry a *Business part* (`Expense.businessPart`) naming a proprietorship and a
share (greater than 0 and at most 1). The household still pays the full bill; only payments on or before the business's
end date deduct on Form T2125. Marking *Work space in home* routes the share to Form T2125 Part 7 (line 9945, ITA s.
18(12)), capped at net business income before home-office expenses with any excess carried forward (line 7O into next
year's line 7L; opening balance in *Work space in home carried forward*). A principal residence rent or property tax
expense with a business part still counts in full for provincial home-occupancy credits.

### HST and associated businesses

A proprietorship charging HST configures *HST* on its business income (`REGULAR` or `QUICK`). Under the quick method,
collected less remitted HST enters Form T2125 lines 3D–3F / 8000 as government assistance (ITA s. 12(1)(x)), forgone
input tax credits on taxable operating expenses deduct on line 9270, and the net cash kept deposits monthly (or draws
from owner funding if negative). Quick-method and small-supplier thresholds combine supplies across the owner's other
proprietorships (ETA s. 123(1)) and across associated corporations and persons under ETA s. 127(1), (2), and (4).

### CPP, RRSP, GIS, and instalments

Net self-employment income (T1 line 27) feeds Schedule 8 Part 4 (or Part 5 alongside employer T4 slips) for CPP
contributions (lines 22200, 31000, and 42100) and the CPP earnings record; electing to stop CPP at 65 without employment
income takes effect the month after turning 65 and starting CPP (CPP Act s. 13(1.2)). Each business's net income or loss
enters RRSP earned income (ITA s. 146(1)). Ending a business offers a GIS statement of estimated income (OAS Act s.
14(2)–(6)). Where personal tax instalments are required and self-employed CPP exceeds the CPP Act s. 33(1) threshold,
quarterly instalments include CPP contributions (s. 33(3)).

## Fields

- `Business.type`: the Form T2125 income type for a sole proprietorship: BUSINESS (T1 lines 13499/13500), PROFESSIONAL
  (13699/13700), or COMMISSION (13899/13900).
