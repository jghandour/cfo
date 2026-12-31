---
title: Filings and minute book compliance
order: 2
operations:
  - accounting-compliance
  - accounting-compliance-years
---

Determines a corporation's required statutory tax filings and corporate-law minute-book entries for a taxation year and
its events (`POST /api/v1/accounting/compliance`), independent of any financial plan, each with its statutory citation
and holiday-adjusted due date.

## Fields

- `ComplianceRequest.province`: Jurisdiction of incorporation whose corporate statute governs minute-book entries.
  Defaults to the default province when omitted.
- `ComplianceRequest.taxYearStart`: First day of the corporation's taxation year.
- `ComplianceRequest.taxYearEnd`: Last day of the corporation's taxation year (on or after `taxYearStart` and within a
  fiscal period).
- `ComplianceRequest.specifiedForeignPropertyCost`: Highest total cost amount of specified foreign property held at any
  time during the taxation year (ITA s. 233.3). Defaults to zero; when above the statutory threshold, Form T1135 is
  required by the T2 filing-due date.
- `ComplianceRequest.hasShareholdersTenPercentOrMore`: Whether any shareholder of a private corporation owns at least
  one-tenth of any class of common or preferred shares (triggers T2 Schedule 50). Defaults to `true`.
- `ComplianceRequest.hasRelatedOrAssociatedCorporations`: Whether the corporation is related to or associated with any
  other corporation (triggers T2 Schedule 9). Defaults to `false`.
- `ComplianceRequest.dividends`: Dividend events declared or paid during the taxation year.
- `ComplianceRequest.redemptions`: Share redemption events during the taxation year (assumed redeemable shares).
- `ComplianceRequest.estateFreeze`: Optional estate freeze event (ITA s. 86 share exchange or s. 85 rollover).
- `ComplianceRequest.windUp`: Optional voluntary winding-up or dissolution event.
- `ComplianceRequest.DividendEvent.type`: `ELIGIBLE`, `NON_ELIGIBLE`, or `CAPITAL`.
- `ComplianceRequest.DividendEvent.payableDate`: Date the dividend becomes payable.
- `ComplianceRequest.DividendEvent.paidDate`: Date the dividend is paid (for capital dividends, the first day any part
  was paid under ITA s. 83(2); for taxable dividends, determines the T5 calendar year). Defaults to `payableDate` when
  omitted.
- `ComplianceRequest.DividendEvent.amount`: Total dividend amount.
- `ComplianceRequest.RedemptionEvent.date`: Date of the share redemption.
- `ComplianceRequest.RedemptionEvent.redemptionProceeds`: Amount paid on redemption.
- `ComplianceRequest.RedemptionEvent.paidUpCapital`: Paid-up capital of the redeemed shares; excess proceeds over
  paid-up capital produce a deemed dividend under ITA s. 84(3) and trigger T5 reporting.
- `ComplianceRequest.EstateFreezeEvent.type`: `SECTION_86` (share reorganization) or `SECTION_85` (rollover requiring
  Form T2057).
- `ComplianceRequest.EstateFreezeEvent.date`: Effective date of the freeze.
- `ComplianceRequest.EstateFreezeEvent.earliestPartyFilingDueDate`: Optional earliest tax return filing-due date of any
  party to a s. 85 election (ITA s. 85(6)); defaults to the earlier of the corporation's T2 due date and the standard
  individual filing-due date of the year following the freeze (assuming a living, non-self-employed individual).
- `ComplianceRequest.WindUpEvent.type`: `VOLUNTARY_DISSOLUTION` (default) or `VOLUNTARY_WINDING_UP`.
- `ComplianceRequest.WindUpEvent.resolutionDate`: Date of the shareholders' special resolution authorizing the
  dissolution or voluntary winding-up.
- `ComplianceRequest.WindUpEvent.discontinuanceDate`: Optional date the corporation discontinues its business
  (accelerates T5 filing for pre-discontinuance payments under ITR s. 205(2) when earlier than the standard February
  deadline).
