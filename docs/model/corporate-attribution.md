# Corporate attribution

## Scope

- Covered: one taxation year of a transfer or loan an individual made to a corporation
  (`POST /api/v1/personal/corporate-attribution`, the `personal-corporate-attribution` tool; no page) — the deemed
  interest included in the individual's income under ITA s. 74.4(2) (T1 line 12100), with paragraphs (d), (e), (f), and
  (g) reported on their own fields (no CRA form shows the working).
- Not covered: docs/model/README.md, Scope (including non-CCPC / foreign-affiliate dividends under s. 90(1), and
  redemptions of shares received on an entered transfer in the projection, where only freezes redeem).

## Sources

- Income Tax Act ss. 74.4, 74.5(1)–(13), 82(1), 120.4(1) "specified individual", 248(1) "small business corporation" and
  "specified shareholder"; Income Tax Regulations s. 4301 (`src/test/resources/law/`).
- Federal personal tax tables (`PersonalTaxRules`) for dividend gross-up rates (s. 82(1)(b)); a year before the first
  stored table is refused on `year` (docs/model/conventions.md, Published and projected years, and indexing).

## How it works

- Exactly one of `transfer` or `loan` is supplied (refused on `transfer` otherwise). Capital dividends are not taxable
  dividends and are refused on `type`.
- Taxation-year alignment: the inclusion is for the individual's taxation year (s. 74.4(2)), while specified-shareholder
  status is for the corporation's taxation year (s. 248(1)). The request carries a single `year` (the individual's
  taxation year); although corporations in the projection support non-December-31 year ends (`taxYearEnd`),
  `CorporateAttributions` passes that calendar `year` for the projection's requests.
- Paragraph (d) is worked once across the year's qualifying periods (throughout which the individual is resident in
  Canada, the corporation is not a small business corporation, and at least one designated person is a specified
  shareholder), not once per designated person — multiple designated persons do not double the interest. Periods are
  split where a person becomes or ceases to be a designated person and the day after each advance, repayment, or
  exchange, starting no earlier than the day after the transfer or loan.
- A designated person (s. 74.5(5)) is the individual's spouse or common-law partner on the day (excluding periods living
  separate and apart by reason of breakdown, s. 74.5(4)), or a person under 18 who does not deal at arm's length with
  the individual or is their niece or nephew. Age 18 is attained at the start of the 18th anniversary (Interpretation
  Act s. 30).
- Outstanding amount (s. 74.4(3)) at the start of each piece: for a transfer, fair market value less non-excluded
  consideration and prior non-excluded consideration received in exchange for excluded consideration; for a loan, prior
  advances less prior non-excluded repayments; never below nil.
- Simple interest (d): each piece's outstanding amount × prescribed rate × days (both ends included) / days in year; a
  rate change within a period splits the period.
- Paragraph (f) is taxable dividends received by the individual on shares received for the transfer (grossed up under s.
  82(1)), excluding dividends deemed by s. 84. Paragraph (g) is grossed-up taxable dividends received from the benefit
  by designated persons who are specified shareholders and specified individuals (resident in Canada at year-end or
  immediately before death in the year, and if not 17 before the year, having a parent resident in Canada at any time in
  the year; one born January 1 seventeen years before the year attains 17 in it, not before it).
- Deemed interest is `max(0, (d) − (e) − (f) − (g))` (T1 line 12100).

## Readings

- Running loan account: repayments beyond what is owed represent the corporation's loan to the individual, which later
  advances repay before lending, so the outstanding amount is total advances less total non-excluded repayments, floored
  at nil.
- Specified shareholder (s. 248(1), without (a) and (d), related corporations limited to non-SBCs): owning at least 10%
  of the issued shares of any class at any time in the year makes the person a specified shareholder for the whole year,
  so s. 74.4(2)(a)'s "throughout which" bites on designated-person status alone. Only designated persons who are
  specified shareholders count for qualifying periods and paragraph (g).
- Living separate and apart (s. 74.5(4)): works by period, not by year, and requires no election (unlike s. 74.5(3)(b)).
  A married spouse living apart remains a spouse and designated person, but counts in no period throughout which they
  live apart.
- Indirect ownership through a corporation: shareholders of a holding corporation own its shares of the target in
  proportion to the fair market value of their shares over all issued shares of the holding corporation (at prior
  year-end values, or opening values in the first year), by analogy with s. 256(1.2)(d) and s. 248(1) "specified
  shareholder" (b), (c).
- Related corporation's shares: counted only on days the other corporation is related to the target, tested on that
  day's holdings and relationships at end of day (`Associations.relatedCorporationsOn`) — on January 1 and each day
  holdings or relationships change.
- Shares at death: holdings are read at end of day, so on a holder's death day their shares belong to their heir or
  estate (s. 70(5)(b); `LifeEvents.findHeir` / `estateHeirs`), consistent with `Associations.holderAtEndOf`. A spouse
  inheriting shares on December 31 is therefore a specified shareholder for that year.

## Conventions

- Timing of changes: advances, repayments, and exchanges change the outstanding amount from the day after they occur,
  keeping the day itself at its opening balance (matching transfers starting the day after) so each day is counted once.
- Valueless holding corporation: where a holding corporation has no net assets or all its shares are worth nil, shares
  are weighted equally by count (matching docs/model/association.md).

## Rounding

- Following docs/model/conventions.md, A form's precision, the deemed interest is written at the cent, half up.
  Paragraph (d) is worked unrounded (`WorkingMoney`) across all periods, dividing by the year's days once (so splitting
  a period does not change the sum) and displayed at the cent; each dividend's taxable amount in (f) and (g) is at the
  cent (T5 box 25 or 11).

## In the projection

- `planning.shareholder.CorporateAttributions` builds each year's facts for entered transfers, estate freezes, and
  shareholder loans flagged `mainPurposeToBenefitDesignatedPerson`, and `HouseholdIncome` adds year-end funding
  dividends and books deemed interest on line 12100 (docs/model/corporations.md).
- Residence comes from the transferor's periods abroad (s. 74.4(2)(b)); household members are non-arm's-length. Share
  holdings are tracked directly and through holding corporations (valued at prior year-end via `ShareValuesAtYearEnd`,
  or opening values in year 1) and trusts (every beneficiary deemed to own all trust shares under s. 248(1)(e) unless
  excluded under s. 74.4(4) via `designatedPersonsExcluded`, no shares of the corporation directly or through other
  corporations, and no payouts while a designated person; docs/model/trusts.md). A corporate beneficiary is deemed to
  own them too, its own owners owning them indirectly by the value of their shares of it, as a holding corporation's; s.
  74.4(4) never takes them out: their interest in the corporation is through the corporate beneficiary, not "a
  beneficial interest in shares ... held by a trust" (s. 248(25)(a) reaches through trusts and partnerships, not
  corporations), and the deed's `designatedPersonsExcluded` bars persons alone, so the corporation is paid all the same
  (no deed term bars corporations a designated person owns: docs/model/trusts.md, Decisions, 7). Owned both as a
  beneficiary and through a corporate beneficiary, the trust's shares count once.
- For entered transfers and freezes, paragraph (f) counts the transferor's/freezor's dividends in proportion to the
  transfer's/frozen shares held on the payment day (excluding shares later rolled out from a trust, and marking
  redemptions on wasting/mixed freezes as s. 84 deemed). For loans, opening balance is an advance on the prior December
  31, reimbursed expenses are advances on payment day, and repayments/draws/calls are repayments on their day; (f) is
  nil. Paragraph (e) is nil for every term (`interestReceived`: a plan's shareholder loan carries no interest).
- Paragraph (g) includes grossed-up split-income dividends paid to designated taxpayers (not TOSI-free), designated
  dependants (directly, via trust, or via shared-class funding), and through trusts under s. 104(19) (not paragraph (f),
  since s. 104(19) deems them on the trust's shares). Trial top-ups include these amounts so fills size accurately.

## Verification

- Meets docs/model/README.md, How each calculator is verified (`coverage + PIT`, outside-in audited, caller-wired).
- Published examples: none (CRA and Finance publish no worked examples of s. 74.4).
- Unit suite (`CorporateAttributionCalculatorTest`, `CorporateAttributionRulesAndValidationTest`) covers 95.3% of
  branches across the calculation and validation classes (enforced by `tools/check.sh`) and 96% of PIT mutations (0
  uncovered, 99% line coverage), allowing the old `CorporateAttributionModel` differential specification to be retired;
  projection wiring is covered by `projections/corporations/corporate-attribution-*` and `ProjectionInvariantsChecks`.
- Its one worked case, (d) less (e) and (f) on a year's loan, is `CorporateAttributionCalculatorTest`'s; validator
  refusals are tested in `CorporateAttributionRulesAndValidationTest`, and the endpoint keeps a wire-contract snapshot
  and one `invalid-*` scenario for the 400 error-response shape.
