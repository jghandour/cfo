# How the engine models the household

The choices behind the engine's tax and benefit rules: what it simplifies, what it leaves out, and why where it isn't
obvious. What each input does is in the guide (`src/main/resources/guide/`), the exact behaviour in the code and the
scenarios. Not tax advice: confirm a real structure with an accountant.

These files describe what the engine does now; what's left to do is docs/roadmap.md's alone. Where a gap matters to a
reader, a file says what the engine does in its place (takes it as, refuses it) and points to the roadmap's section,
without restating its entry.

## Scope

What the calculators and the projection cover, and what they leave out by the owner's decision: the one list, which
AGENTS.md's Scope (the rule for building), each calculator's file here and each guide section point to. Each item says
what the engine does when a request reaches it.

Out of scope, not to be built:

- Countries other than Canada and the United States (the owner): no other country's social security agreement, pension,
  tax, treaty or residence rule, nor a third country's part in an agreement (the Canada-US agreement's third-state
  totalization). The OAS reads the Canada-US agreement alone (reference/oas/agreements.json): an agreement period or a
  period abroad naming another country is refused, on its `country` ("only the Canada-United States agreement is
  modelled"), in the OAS estimate, the GIS's facts and a plan's person alike.

- Corporations other than the household's own Canadian-controlled private corporations, operating (active business
  income) or holding (investments) (the owner): banks, insurers, credit unions and co-operatives; resource corporations
  (Crown royalties, flow-through shares, Part XII.6); public and other non-CCPC corporations (the low-rate income pool);
  non-resident corporations (Part XIV); foreign affiliates and FAPI; film, media and other sector credits; farming and
  fishing rules; large-corporation rules (Ontario's corporate minimum tax, Schedule 510); manufacturing and processing.
  A plan's corporation is taken to be one of the household's CCPCs; no field of a request can say otherwise (the
  corporate tax and HST requests take amounts and a province, never a kind of corporation), so nothing is refused.

- What excludes a person from the sales tax credits but a household in the plan never meets (the owner's rule: a fact
  the law asks becomes an input only where a plan can reach it): confinement to a prison for 90 days (ITA s.
  122.5(2)(b)), tax exemption under s. 149(1)(a) or (b) ((d)), a special allowance under the Children's Special
  Allowances Act ((e)), a non-resident spouse of someone deemed resident ((c)(i), (ii)), a child who is married or a
  parent (the qualified dependant's (d)), a child under 19 who leaves home (no longer "resides with the individual", the
  qualified dependant's (b): the plan has no date a child leaves, its children living at home until 19), and bankruptcy
  or prison revoking a request for Ontario's single payment (Taxation Act, 2007 s. 103.3(3.3) 1, 4). The request has no
  field for them; the credits are worked out as if none applied.

- What excludes a person from the Canada workers benefit but a household in the plan never meets (the same rule):
  confinement to a prison for 90 days or more, and tax exemption under s. 149(1)(a) or (b) (ITA s. 122.7(1) "ineligible
  individual" (a), (c)), and an election under s. 122.7(1.1) (working income without s. 81(1)(a) and (4)). The request
  has no field for them; the benefit is worked out as if none applied.

- What excludes a person from Ontario's LIFT credit but a household in the plan never meets (the same rule): bankruptcy
  in the year, a return filed by a trustee in bankruptcy, and confinement to a prison over the year's turn and its first
  179 days (Taxation Act, 2007 s. 21.1(2)(e) to (g)). The request has no field for them; the credit is worked out as if
  none applied.

- A transfer of a deceased's rights or things to a beneficiary (ITA s. 70(3); the owner): the plan has no field for it;
  a salary owed at a death is the deceased's income under s. 70(2), on the final return or the rights or things return,
  with no transfer (docs/model/payroll.md, Readings).

- Registered Disability Savings Plans (RDSP, ITA s. 146.4), Canada Disability Savings Grants and Bonds, and an RESP's
  accumulated income payment rolled over to an RDSP (ITA s. 146.1(1.1), (1.2)) (the owner): no request has a field for a
  plan, its contributions, grants, bonds or payments. A plan holds none; an RESP's accumulated income payment is the
  subscriber's, taxed (docs/model/resp.md), and the personal tax return's RDSP income and repayments are nil.

- A loan between the plan's corporations (`interCorporateLoans`, docs/model/corporations.md) settled for less than it's
  owed (s. 80, 80.01, 40(2)(g)(ii), 50(1)) (the owner): at a closing, what the borrower can't pay is lost to the lender
  with `INTER_CORPORATE_LOAN_NOT_REPAID`; neither return takes the settlement (no forgiven amount for the borrower, no
  loss for the lender). No field expresses a settlement, so nothing is refused. A shareholder loan account or a debt due
  from a shareholder naming a corporation is refused and pointed to `interCorporateLoans` (`KnownLoanShareholders`,
  `ShareholderDebtsRepaid`, on its `shareholderId`).

- Interest between the plan's corporations unpaid at the end of the second year after the year it accrued in (s. 78(1))
  (the owner): the projection pays it each December 31 out of the borrower's cash, and a borrower that funds none of it
  for two years gets `CORPORATE_SHORTFALL` warnings; neither s. 78(1)(a)'s inclusion in the borrower's income nor (b)'s
  agreement is booked. No field, so nothing is refused.

- Interest between the plan's corporations above a reasonable amount (s. 20(1)(c): "or a reasonable amount in respect
  thereof, whichever is the lesser") (the owner): the rate the plan gives is taken as reasonable and deducted whole. No
  field, so nothing is refused.

- Rents or royalties from an associated corporation deemed active business income (s. 129(6)) (the owner), in the
  corporate tax calculator and the plan: `rentalIncome` names no payer, and the plan has no rent between corporations;
  they're taken as from none. Only interest is deemed (`fromAssociatedCorporations`). Nothing is refused.

- Interest a lender incurred to earn the associated corporation's deductible interest (s. 129(6)(a)(ii)), in the plan
  (the owner): the plan traces none of a corporation's expenses to a loan, so the lender's deemed active business income
  is the borrower's deductible interest with nil taken off. The calculator takes the amount as given.

- A redemption of the shares taken for an entered transfer to a corporation, reducing its outstanding amount under
  corporate attribution (ITA s. 74.4(3)(a)(ii)) (the owner): the plan can't redeem such shares; only an estate freeze
  redeems shares, and a freeze's redemptions reduce its outstanding amount (docs/model/corporations.md). No field can
  express it, so nothing is refused; a transfer's outstanding amount is its value less its other consideration
  throughout.

- The holidays a federal time limit runs past that no data has (a municipality's civic holiday, a day a lieutenant
  governor proclaims): docs/model/conventions.md, Dates and the calendar. A request names no municipality; a day due on
  one stays on it.

- Property at death: see `src/main/resources/scope/estate-property-at-death.json` (and docs/model/property-at-death.md,
  Scope).

- A family trust in the plan (docs/model/trusts.md): out, refused: a trust created before 1972 (s. 104(4)(b)(i), s.
  122(2)'s pre-June 18, 1971 trusts; `TrustsCreatedInTime`, on the trust's `created`), and a plan trust as another plan
  trust's beneficiary (a beneficiaryId naming a trust: "must be a person's or a corporation's id"), a corporation
  outside the plan as a beneficiary (the same refusal: the plan's corporations are the household's own), a corporation
  as a beneficiary of an alter ego or joint spousal or common-law partner trust ("a corporation as a beneficiary of an
  alter ego or joint trust isn't covered"), and a rollout (s. 107(2)) to a corporate capital beneficiary ("a rollout to
  a corporation isn't covered"). Out, not built (the plan can't express them): a fixed-share or non-discretionary family
  trust (the association calculator takes one, s. 256(1.2)(f)(iii)), a non-resident trust or beneficiary (s. 94, Part
  XII.2), a trust holding another trust's units or property other than a corporation's shares, non-registered
  investments and cash, a beneficial interest bought (not a personal trust, s. 248(1)), s. 104(18)'s amounts held for a
  minor, the preferred beneficiary election (s. 104(14)), trust-to-trust transfers (s. 104(5.8)), the accrual of
  interest owed but unpaid on a loan to the trust (s. 12(3), (4), 20(1)(c) "payable": with `interestPaid` false none is
  paid, so the lender includes none and the trust deducts none), and a rollout beneficiary's death within the 30 days
  after (s. 40(3.3)(c): not treated apart).

- Corporate tax and the passive income planner: see `src/main/resources/scope/corporate-tax.json`,
  `src/main/resources/scope/corporate-tax-passive-income.json`, and `src/main/resources/scope/planning.json` (and
  docs/model/corporate-tax.md, Scope).

- Shares at death (including the post-mortem pipeline and earlier-estate share redemptions): see
  `src/main/resources/scope/estate-shares-at-death.json` (and docs/model/shares-at-death.md, Scope).

- Leaving Canada for tax (the owner, out of scope for now, not a priority): a person who ceases to reside in Canada is
  still taxed as a resident of their province throughout; no departure tax (ITA s. 128.1(4)'s deemed disposition, s.
  220(4.5)'s security), no non-resident's tax (Part XIII on pensions and benefits, s. 212(1)(h), (q); the OAS recovery's
  withholding, s. 180.2(4)), no s. 217 election and no part-year return (s. 114). A plan's `CEASED_TO_RESIDE` period
  abroad is accepted: the benefits, TFSA room, locked-in unlocking, spousal attribution's periods (s. 74.1(1), 74.2(1)),
  corporate attribution's (s. 74.4(2)(b)), the spousal RRSP's attribution and its hold on a spousal plan's withdrawal
  (s. 146(8.3)) read it; the personal tax doesn't.

- Two people who aren't a couple sharing a dependant who is an infirm adult (the owner; to be revisited if a plan needs
  it): refused, a personal tax request's on the dependant's `claimantIds` (`ShareableApart`: "must not be both of two
  who aren't a couple for an infirm adult"), a plan's on the dependant, an infirm child of both who is 18 or older in a
  year the two taxpayers aren't a couple (`DependantsShareableApart`). The rest of two who aren't a couple is
  calculated: a separated year, the years before a union, a death, children under 18 either may claim.

- Separation beyond what a separated year already stops (splitting, CPP sharing, the spouse amount, spousal RRSP
  attribution, the rollover at death) (the owner): no division of property (s. 73(1), 146(16)), no split of CPP credits
  at a separation in the plan (a CPP record's `divisions`, a division already made, is taken), no support payments (nor
  s. 118(5)'s denial of the s. 118(1) amounts that comes with them), and one household continues, paying the budget and
  claiming the dependants. No field expresses them, so nothing is refused.

- A closing corporation holding shares of another of the plan's corporations still open after its closing day, with no
  corporation holding all its shares (the owner): with no 90% corporate holder (s. 88(1)) the shares pass at their fair
  market value on the closing day (s. 69(5)(a), 84(2)), and with other holders beside the parent their part does, a
  value the plan doesn't have mid-year. Refused, on the corporation's `closes` ("can't distribute another plan
  corporation's shares with no 90% corporate holder, or with other holders beside it: not covered (one corporation must
  hold all its shares)").

- A year before the first one a calculator has tables or amounts for (the CPP's and OAS's first stored month, a benefit
  year, a payroll year, a LIF's maximum tables, a plan's start): refused, on the year's field, the error naming the
  limit (docs/model/conventions.md, Published and projected years). A pension first paid before the first month the OAS
  has shows the months from then on, its nominal break-even against 65 left out.

- What the personal tax return asks but its request has no field for (the same rule): for employment expenses, each
  kind's own limit, a commission employee's expenses up to their commissions (s. 8(1)(f)), a motor vehicle's allowance,
  interest and capital cost allowance (s. 8(1)(h.1), (j)), the home office's limit to the employment income (s. 8(13)),
  the meals' 50% (s. 67.1) and T691's lines 71 to 75; for moving expenses (s. 62) and the disability supports deduction
  (s. 64), Form T1-M's and Form T929's own limits (`movingExpenses` and `disabilitySupportsDeduction` are deducted as
  claimed); for child care expenses, s. 63(1)(a)'s limit with clause (D)'s weeks where the household's amount doesn't
  say which of two paid it, C(ii)'s months of the other's part-time study, the deduction while at school (s. 63(2.2),
  (2.3)) and the boarding school or camp limit (s. 63(3) (c)); for adoption expenses, the division of one child's credit
  between two who adopt (s. 118.01(3): the whole of each child's is on the return it is entered on); for a dependant's
  caregiver amount (s. 118(1)(d)) and disability amount transferred (s. 118.3(2)), their division between two who may
  each claim it (s. 118(4)(e), 118.3(3): each is claimed whole by one claimant, the dependant's `caregiverClaimantId`
  and `disabilityClaimantId`); for a death, the separate return of a proprietor's or partner's business income (s.
  150(4)(b): a proprietorship's fiscal period is the calendar year, s. 249.1(1), so no death comes after one ending in
  the year, and partnerships are out); for tuition, the Canada training credit (s. 122.91) with its reduction of the
  credit (s. 118.5(1.2)) and a married student's transfer to a parent (s. 118.9), and the credit for interest on a
  student loan (s. 118.62, line 31900: a plan has no student loan; the owner); for the instalments, a farmer's or
  fisher's single instalment (s. 155, December 31: the request can't say the chief source of income is farming or
  fishing); for a final return, the capital gains deduction claimed in life, which would reduce the net capital losses
  it deducts, in a plan, the carry-back of donations from the year of death to a year before the plan's start (s.
  118.1(1) "total charitable gifts" (c)(i)(B): the plan has no return for it, so a death in its first year carries
  nothing back, as a loss of that year carries nothing back); for gifts, cultural and ecological gifts (s. 118.1(1)
  "total cultural gifts", "total ecological gifts": every gift a request gives is a charitable gift); for an eligible
  dependant or caregiver, their residence in Canada (s. 118(1)(b)(ii)(A), 118(6)(b), taken as met); for a plan's
  opening, one person's own donations (the opening's are the pool's). The year is worked out as if none applied. The
  projection claims no adoption expenses (line 31300: a plan has no adoption, its expenses or its adoption period).

- What the property at death calculator leaves out beyond the list above (the same rule): life insurance policies (s.
  70(5.3); modelled in shares-at-death), what a TFSA earns after the death (s. 146.2(9)), a passenger vehicle that was
  designated immediate expensing property (s. 13(7)(i), Reg. 1104(3.1): taken as none), a separate class elected (Income
  Tax Regulations s. 1101(5b.1), (5p), (5s): the request refuses a second class of one number for the rental or one
  business, but for a rental building of its own), a rental building acquired, or begun, before 1972 (Reg. 1101(1ac)'s
  exception: the request takes every building of $50,000 or more as a class of its own) and a leasehold interest as
  rental property (Reg. 1100(14)(b)) (otherwise the classes are as the request gives them, Reg. 1101(1), (1ae)), a
  refund of premiums or designated benefit paid to a mentally infirm spouse, child or grandchild and transferred to a
  qualifying trust annuity for a lifetime benefit trust (s. 60.011(1) to (3), 60(l)(ii), (v): the request has no field
  for the infirmity's trust or its election; a spouse's or infirm child's transfer goes to their own RRSP, RRIF or
  annuity), a term-to-18 annuity acquisition date separate from death (s. 60(l)(ii)(B): the child's whole age at the end
  of the year of death is used when `birthDate` is given), a change in how much of a residence earns income since it was
  acquired and the elections on a change of use (s. 13(7)(d), 45(1)(c), 45(2), (3): `incomeUseShare` is the use
  regularly made since the deceased acquired it), and a non-resident qualifying survivor's refund of premiums or
  designated benefit, put on their T1 lines as a resident's (accepted, as Leaving Canada for tax above: a non-resident's
  Part I tax reaches only what s. 2(3) names, so the payment would bear Part XIII tax, 25% of an RRSP's (s. 212(1)(l))
  or a RRIF's (q) payment but for the part transferred to their RRSP, RRIF or s. 60(l)(ii) annuity, or tax on an s. 217
  election: a treaty's rate and s. 217's limits not modelled). The deceased's side is the law's whatever the recipient's
  residence (s. 146(1) "refund of premiums").

- What the plan leaves out of an earlier death's estate holding part of a plan corporation
  (docs/model/shares-at-death.md, In the projection): its shares sold in place of redeemed (to the holders left or
  outside the plan), or distributed to its heirs in kind; a redemption on another day than the earlier estate's (the day
  after the year of the death); a price other than the shares' value (s. 69(1)(b), 15(1): the plan pays the value); no
  field expresses them, nothing is refused. Refused: part held through a corporation the estate winds up (its holding
  corporation holding the other part's shares beside other holders), and a redeeming corporation holding another plan
  corporation's shares (it would pay from its subsidiary's dividends first), each on the holding's `holderId`
  (`EarlierEstates`, `EarlierEstateAndClosingValidationTest`); and one corporation redeeming two earlier estates' shares
  (on the corporation).

- Deaths on days other than December 31 in the projection (the owner): every plan death occurs on December 31 of the
  taxpayer's `lifeExpectancy` year (`Timeline.peopleEvents`), so mid-year death rules in the projection (mid-year GIS
  and Allowance survivor switch, death-month child benefits booked to the estate, pre-December-31 CWB advance and
  eligible-dependant checks, mid-calendar-year corporate closing, and the graduated rate estate stub-period election
  under ITA s. 104(23)(d)) are not reached; standalone calculators that accept a death date continue to support any
  date. No plan request field accepts a death date, so nothing is refused.

- What a death in the plan leaves out (docs/model/estates.md): what CRA could recover from those who took the deceased's
  property (s. 160, 160.2: an estate that couldn't pay its debts shows a negative `afterTaxEstate`); and the wills the
  plan doesn't give (every person is taken to have one leaving what they hold alone to their spouse): an intestacy's
  preferential share and its other heirs by name (Ontario's Succession Law Reform Act, s. 45 to 47; a will's gift over
  and estate trustees are given, `giftOverBeneficiaries` and `estateTrusteeIds`, for association alone, the estate's and
  the trusts the testator was the last trustee of, docs/model/association.md), a common-law partner's gifts (the Act's
  spouse is married; the plan gives a separated common-law partner nothing anyway), a divorced spouse's gifts kept by a
  contrary intention (the plan passes nothing to a former spouse), a testamentary trust a will creates (a qualified
  disability trust among them, s. 122(3)), lex situs for wills on out-of-province real estate (SLRA s. 36(1)) and
  support claims against the estate (Part V). No field expresses them; nothing is refused.

- What the plan's corporations leave out (docs/model/corporations.md): a holding company that trades actively enough to
  carry on a business under TOSI; the further 10% tax on a designation meant to inflate the GRIP (ITA s. 185.1(1)(b),
  the definition's (c)), which turns on purpose, so isn't charged; the capital gains exemption at a freeze and a freeze
  under s. 85; and the s. 70(6.2) election on a class the deceased holds only through a trust's distribution (s.
  107(2)): the field is on the holdings entered; a class held so beside an entered holding joins its pool (s. 47(1)),
  the number elected of it all. A change of year end (ITA s. 249.1(7): only with the Minister's concurrence): a
  corporation's year ends on its `taxYearEnd` every year. A fiscal period of 52 or 53 weeks ending on a weekday (s.
  249.1(1)(a) allows one ending within 53 weeks of its start): each year ends on the same month and day. A bonus accrued
  at the year end and paid within 180 days after it (s. 78(4)): the plan declares no bonus at a year end to pay later;
  its salaries and bonuses are paid when due, and only what its cash can't pay is owed, deducted as s. 78(4) has it
  (docs/model/corporations.md, Salaries and arrears). No field expresses them; nothing is refused.

- An acquisition of control ending a plan's corporation's year where it doesn't end December 31 (ITA s. 249(4)(a),
  251.2(2)(a); docs/model/corporations.md). At a death: the estate acquiring the shares because of the death is none,
  nor is a person related to the deceased acquiring them from it (s. 256(7)(a)(i)(C), (D)). The plan passes a holder's
  shares to the spouse who takes them by the will (related, s. 251(6)(b), (b.1); `LifeEvents.findHeir`,
  docs/model/estates.md) and otherwise leaves them in the estate, which holds them to a wind-up or a redemption: it
  never passes them from an estate to another heir. A corporation with a `taxYearEnd` other than `--12-31` is refused,
  on that field (`YearEndHeirsRelated`: "an heir not related to the deceased would acquire control (ITA s. 249(4)): not
  covered"), where a taxpayer holding its shares (directly, by a freeze's new shares, or through a corporation of the
  plan) dies before the plan's last year, the other taxpayer doesn't take them by the will, and a holder of the
  corporation besides isn't one the request shows related to the deceased. The other taxpayer takes them where they are
  the spouse at the death (a union begun and not ended by a separation or divorce, so that the province's succession law
  revokes nothing, a common-law union from its `startDate`, the day they became common-law partners, s. 248(1)
  "common-law partner", and ended, as the plan has its unions by calendar year, by an `endDate` in the death's calendar
  year or before; with no union given, two taxpayers are spouses) and outlive the year (`LifeEvents.findHeir`): they
  acquire from the estate as one related ((D)), and the estate holds none to redeem. Otherwise the estate holds them to
  a wind-up or a redemption, which may give the remaining holders control, spared only where each who controls after
  "was related ... to the corporation ... immediately before the death" (s. 256(7)(a)(ii)(B)): it passes only where
  every other holder, through trusts to their trustees (named and new) and through the plan's corporations to their
  holders, is related to the deceased as the request shows (s. 251(6): the other taxpayer their spouse or common-law
  partner at the death, or married to them and not divorced; a parent or grandparent dependant of theirs,
  `descendantIds`; a child dependant of theirs, `ParentRelationship` or none named, or of their spouse), and to each
  other as the request shows: the spouse to every other (s. 251(6)(b), (b.1): married to, or in a common-law partnership
  with, one connected by blood to them, or the parent of their own child), a parent or grandparent dependant to a child
  dependant of a taxpayer it is the ancestor of ((a): "other descendant"), two child dependants of one taxpayer ((a):
  "brother or sister"). With the deceased they are then one related group (s. 251(4)) holding every share, each related
  to the corporation (s. 251(2)(b)(ii)); related to the deceased alone isn't enough (the deceased with 10% and three
  holders of 30%, each related to the deceased and not to one another: no related group need control it). Not shown
  related, so refused: two parent or grandparent dependants, and the spouse's own child beside the deceased's parent or
  own child (whether s. 252(1)(c), a spouse's child among a taxpayer's children, reaches (a)'s "other descendant" and
  "brother or sister" is left unread, the rule refusing). The trustees after a trustee's death needn't be related to
  each other: (i)(A) tests each acquirer against the one acquired from. Conservative: the votes aren't weighed, and
  anyone else (an outside person, a sibling, a trust with no trustee named) may not be related. A dependant holding its
  shares whose `lifeExpectancy` ends before the plan's last year is refused too, on the same field and message: the plan
  says nothing of who takes from a dependant's estate. A death in the plan's last year leaves the shares in the estate
  to the closing ((C)): nothing is refused for it. Shares a trust holds (directly, by a freeze's new shares, or through
  a corporation of the plan) are its trustees' (s. 104(1)), and a trustee's death passes them to the other or new
  trustees, not through the estate, so (C) and (D) don't reach it, and s. 256(7)(i), the exception for a change of
  trustee, needs a trust whose distributions depend on no discretionary power, which a family trust's do: refused on the
  same field ("a trustee not related to the deceased would acquire control (ITA s. 249(4)): not covered") where a
  trustee who is a taxpayer dies before the plan's last year and the trustees after (the other trustees living, else
  `newTrusteeIds`, else the last trustee's estate trustees, which the rule doesn't read, conservatively refusing) aren't
  all related to the deceased as the request shows (as for the estate's holders above; (A): acquired from one they are
  related to), or where a dependant trustee's `lifeExpectancy` ends before the plan's last year. Conservative: the
  request says neither whether the trust controls the corporation nor how anyone else is related to the deceased. The
  other acquisitions of control a plan can express, with no death, are refused on the same field, s. 256(7)(a) sparing
  shares acquired or redeemed only where the one acquiring, or each who controls after, was related to the transferor or
  to the corporation immediately before ((i)(A), (B), (ii)(A)), which turns on who controls it (s. 251(2)(b)), the votes
  not weighed: a freeze on the corporation or on a corporation of the plan holding its shares (`YearEndNoFreeze`: "a
  freeze's new shares or its redemptions could move control (ITA s. 249(4)): not covered"), its new shares' issue and
  its frozen shares' redemptions able to move control, the rule not working out who controls the corporation before and
  after, on which a subscriber's being related to it turns even for the freezors' child, and a trust being connected to
  no one by blood, marriage or adoption (s. 251(6)); and a trust holding its shares, directly or through a corporation
  of the plan, that rolls them out to its beneficiaries (s. 107(2); `YearEndNoRollout`: "a trust's rollout could give a
  beneficiary control (ITA s. 249(4)): not covered"). A trust becoming subject to a loss restriction event while it
  controls the corporation deems its control acquired (s. 256(7)(h)); the trust's event is a person becoming a
  majority-interest beneficiary (s. 251.2(2)(b)(ii)), measured by the fair market value of the interests (s. 251.1(3)),
  which the words leave open for a discretionary trust (s. 251.2(1) takes the definition, not s. 251.1(4)(d)(i)'s
  discretion deemed exercised), s. 251.2(3)(b) sparing a change only where each majority-interest beneficiary after was
  affiliated with the trust before: a trust holding its shares (directly, by a freeze's new shares, or through a
  corporation of the plan) whose beneficiaries the plan changes before its last year (a taxpayer beneficiary dying
  before it, a dependant beneficiary's `lifeExpectancy` ending before it, a dependant beneficiary born after the start,
  a corporate beneficiary that may cease before it: its `closes` before it, or one not placed, or a taxpayer holding it
  dying before it, their estate able to wind it up) is refused, conservatively (`YearEndTrustBeneficiariesKept`: "a
  change in a trust's beneficiaries could deem control acquired (ITA s. 256(7)(h), 249(4)): not covered"). An estate's
  redemption of the shares it holds, giving the remaining holders control, is spared only where each was related to the
  corporation immediately before the death (s. 256(7)(a)(ii)(B)); an estate holds shares before the plan's last year
  only where a taxpayer holding them dies then with no spouse taking them, which `YearEndHeirsRelated` refuses already,
  so nothing more is refused for it. Control here is control by votes: s. 251.2(2)(a) reads "control of the corporation
  is acquired", and s. 256(5.1)'s control in fact applies only "where the expression 'controlled, directly or indirectly
  in any manner whatever,' is used", so influence without votes (s. 256(5.1)) and the association rules' deemed control
  (s. 256(1.2), "for the purposes of this subsection and subsections 256(1), 256(1.1) and 256(1.3) to 256(5)") move
  nothing.

- What the projection leaves out beside the lists above (docs/model/projection.md): unrelated co-habitants (CPP's
  cohabitation test alone reads them, docs/model/cpp.md); spousal attribution's gifts to minors (s. 74.1(2)) and
  fair-value sales (s. 74.5(1)), none attributed; and a permanent policy's cash value's growth, surrender and policy
  loans (its values come by policy year from the insurer's illustration). No field expresses them; nothing is refused.

- The lifetime capital gains exemption (ITA s. 110.6; the owner): qualified small business corporation shares and
  qualified farm or fishing property, the cumulative limit and its indexing, the cumulative net investment loss and
  allowable business investment losses that reduce it, its use at death or on a sale, and the s. 84.1(2)(a.1)(ii)
  hard-cost grind on an estate's pipeline (`pipeline.capitalGainsDeductionClaimed` stays as given). No deduction is
  taken: T1 line 25400 is nil, every taxable capital gain is taxed (the property at death and shares at death
  calculators' too), and no request field can claim it, so nothing is refused.

- Employer pensions (defined benefit, defined contribution, DPSPs), annuities and segregated funds, and owner-manager
  plans (IPPs and RCAs) (the owner): no request field expresses them (a plan's pension adjustment on salary is taken as
  given); nothing is refused.

- Planned Lifelong Learning Plan withdrawals in the projection (ITA s. 146.02; the owner): the RRSP calculator models
  the Lifelong Learning Plan in full and a plan carries forward an opening participation period's repayments, shortfalls
  and death/departure inclusions, while planned Home Buyers' Plan withdrawals are supported on a dated `HOME` purchase
  (`Property.Purchase.homeBuyersPlanWithdrawals`, docs/model/rrsp.md). No plan field initiates a new Lifelong Learning
  Plan withdrawal, so nothing is refused.

Not yet, on the roadmap (the owner's decision, with the entry that holds it):

- Provinces other than Ontario: the engine is built for every province, with Ontario's rules the only ones in
  (docs/designs/other-provinces.md); Quebec's QPP, QPIP, QST and return with them. A request naming another province is
  refused on its field ("must be one of ON: no other province's rules are modelled", `JsonErrors`). With them, locked-in
  plans under another province's pension law (federal and Ontario's are in), and an HST business's supplies made in
  another province (`src/main/resources/scope/hst.json`: the HST request takes every sale as made in its one province,
  so nothing is refused).

- A corporation with places of business in several provinces (Reg. 402(3),
  `src/main/resources/scope/corporate-tax.json`, docs/designs/other-provinces.md): its income allocated among them; one
  province takes it all, with a warning when its holders live in more than one (docs/model/corporate-tax.md).

## Files

- [conventions.md](conventions.md): what every calculator and the projection share: solved amounts, dates, years and
  indexing, nominal and real, splitting an amount at the cent, ties between elections, a form's precision, arm's length.
- [oas.md](oas.md): Old Age Security.
- [cpp.md](cpp.md): the Canada Pension Plan.
- [gis.md](gis.md): the Guaranteed Income Supplement, the Allowance and Ontario's GAINS.
- [child-benefits.md](child-benefits.md): the Canada child benefit and Ontario's child benefits.
- [sales-tax-credits.md](sales-tax-credits.md): the GST/HST credit and Ontario's trillium benefit.
- [rrsp.md](rrsp.md): RRSP deduction limits and contributions.
- [tfsa.md](tfsa.md): TFSA room and the tax on an excess.
- [fhsa.md](fhsa.md): FHSA participation room, annual limit, deduction and the tax on an excess.
- [resp.md](resp.md): RESP grants (CESG, CLB), educational assistance payments, accumulated income payments and excess
  tax.
- [withdrawal-limits.md](withdrawal-limits.md): RRIF and LIF limits and locked-in rules.
- [probate.md](probate.md): Ontario's estate administration tax.
- [land-transfer-tax.md](land-transfer-tax.md): Ontario's land transfer tax, Toronto's municipal land transfer tax, and
  first-time homebuyer refunds.
- [real-property.md](real-property.md): real property dispositions, principal residence exemption, and flipped property
  rules.
- [payroll.md](payroll.md): CPP, EI and income tax withholding on pay, and payroll taxes.
- [hst.md](hst.md): the GST/HST return and its supply tests.
- [personal-tax.md](personal-tax.md): a person's T1 and ON428, credits, losses and instalments.
- [corporate-tax.md](corporate-tax.md): a corporation's T2, its tax, notional accounts and instalments.
- [association.md](association.md): related and associated corporations, T2 Schedule 9.
- [capital-property.md](capital-property.md): superficial and suspended losses, for people and corporations.
- [estate-tax.md](estate-tax.md): a trust's tax (the T3), a graduated rate estate's or another's.
- [shares-at-death.md](shares-at-death.md): a private corporation's shares at a death.
- [property-at-death.md](property-at-death.md): capital property, a residence, RRSPs, RRIFs and TFSAs at a death.
- [shareholder-debts.md](shareholder-debts.md): what a shareholder owes their corporation (s. 15(2), 80.4).
- [tosi.md](tosi.md): tax on split income's exclusions (s. 120.4(1), (1.1)).
- [corporate-attribution.md](corporate-attribution.md): interest deemed on a transfer or loan to a corporation (s.
  74.4(2)).
- [spousal-attribution.md](spousal-attribution.md): income and gains on property given or lent to a spouse (ss. 74.1(1),
  74.2(1)).
- [projection.md](projection.md): the plan: household and time, flows, accounts and investments, drawdown and funding,
  property and insurance, the first and last deaths' shares.
- [corporations.md](corporations.md): the plan's corporations: their year, dividends and pools, shareholders, TOSI,
  freezes.
- [estates.md](estates.md): deaths in the plan: rollovers, the estate.
- [trusts.md](trusts.md): a family, alter ego or joint partner trust in the plan: its shares and investments (the
  accounts it's given, each owner's share their own transfer), its T3 each year.
- [stress.md](stress.md): stress cases, market paths and the simulation.
- [optimizer.md](optimizer.md): the searches over a plan's decisions.
- [accounting.md](accounting.md): corporate books, T2 reconciliation, filings and minute book compliance, GIFI Schedules
  100 and 125, and local books storage.

## How each calculator is verified

Every calculator meets docs/testing.md's universal criteria for complete, enforced automatically by the build's rule
tests: either an isolated reference model (`SpecificationIsolationTest`, `SpecificationRulesTest`) with exact agreement,
no tolerances or leftover switches, and one 20,000-case comparison within its budget (`tools/long-running.sh`,
docs/performance.md, The budgets) — kept for the four core calculators (CPP, payroll, personal tax, corporate tax) — or
permanent JaCoCo branch coverage (>= 95%) and PIT mutation gates (`coverage-verified.txt`, `coverage-gates.json`) for
the 25 calculators under coverage and mutation gates (22 retired models plus the 3 accounting calculators); Scope
pointers in its model doc and guide (`SpecificationRulesTest`); `WorkingMoney` / `Money` with no floating point or
`ThreadLocal` (`ConventionRulesTest`); form-line precision on every request and response
(`ValidatingCalculatorsBeanConfig`); pure `Default*` calculators with searches and optimization in `Electing*`
(`ConventionRulesTest`); and the projection reading its figures (`ArchitectureRulesTest`, `ProjectionInvariantsChecks`).
What a calculator still lacks, and every defect found in it, is on docs/roadmap.md under its calculator, not here.

Every calculator has its endpoint and its MCP tool; the 8 standalone Vue SPA calculator pages are personal tax, CPP,
OAS, TFSA, FHSA, RESP, passive income, and payroll (docs/ui.md). The rest are worked through the API, the tools and the
plan, their inputs explained in the guide's sections the tools link to.

The table lists the verification state of each calculator alongside the criteria that vary across calculators:

| Calculator                                                   | Verified        | Outside-in audited | Caller-wired | Published examples (4) | Forms (6) | Optimizing (10) | Worked examples |
|--------------------------------------------------------------|-----------------|--------------------|--------------|------------------------|-----------|-----------------|-----------------|
| CPP                                                          | reference model | yes                | yes          | yes                    | yes       | n/a             | n/a             |
| OAS                                                          | coverage + PIT  | yes                | yes          | yes                    | yes       | n/a             | yes             |
| GIS and the Allowance                                        | coverage + PIT  | yes                | yes          | yes                    | yes       | n/a             | yes             |
| RRSP                                                         | coverage + PIT  | yes                | yes          | yes                    | yes       | n/a             | yes             |
| TFSA                                                         | coverage + PIT  | yes                | yes          | yes                    | yes       | n/a             | n/a             |
| FHSA                                                         | coverage + PIT  | yes                | yes          | yes                    | yes       | n/a             | yes             |
| RESP                                                         | coverage + PIT  | yes                | yes          | yes                    | yes       | n/a             | yes             |
| RRIF and LIF limits                                          | coverage + PIT  | yes                | yes          | yes                    | n/a       | n/a             | yes             |
| Child benefits                                               | coverage + PIT  | yes                | yes          | yes                    | yes       | n/a             | yes             |
| Sales tax credits                                            | coverage + PIT  | yes                | yes          | yes                    | yes       | n/a             | yes             |
| Payroll                                                      | reference model | yes                | yes          | yes                    | yes       | n/a             | yes             |
| HST                                                          | coverage + PIT  | yes                | yes          | yes                    | yes       | yes             | yes             |
| Probate                                                      | coverage + PIT  | yes                | yes          | yes                    | yes       | n/a             | yes             |
| Land transfer tax                                            | coverage + PIT  | yes                | yes          | n/a                    | n/a       | n/a             | n/a             |
| Real property                                                | coverage + PIT  | yes                | yes          | yes                    | yes       | yes             | yes             |
| Personal tax                                                 | reference model | yes                | yes          | yes                    | yes       | yes             | yes             |
| Corporate tax (with the passive income planner on its lines) | reference model | yes                | yes          | yes                    | yes       | yes             | yes             |
| Association                                                  | coverage + PIT  | yes                | yes          | yes                    | yes       | n/a             | yes             |
| Capital property                                             | coverage + PIT  | yes                | yes          | n/a                    | yes       | n/a             | yes             |
| Estate income tax (T3)                                       | coverage + PIT  | yes                | yes          | yes                    | yes       | yes             | yes             |
| Shares at death                                              | coverage + PIT  | yes                | yes          | yes                    | yes       | yes             | yes             |
| Property at death                                            | coverage + PIT  | yes                | yes          | yes                    | yes       | n/a             | yes             |
| TOSI exclusions                                              | coverage + PIT  | yes                | yes          | yes                    | n/a       | n/a             | yes             |
| Corporate attribution                                        | coverage + PIT  | yes                | yes          | n/a                    | n/a       | n/a             | yes             |
| Spousal attribution                                          | coverage + PIT  | yes                | yes          | yes                    | yes       | n/a             | n/a             |
| Shareholder debts                                            | coverage + PIT  | yes                | yes          | yes                    | n/a       | n/a             | n/a             |
| T2 reconciliation (`accounting.reconcile`)                   | coverage + PIT  | yes                | yes          | n/a                    | yes       | n/a             | n/a             |
| Filings and minute book compliance (`accounting.compliance`) | coverage + PIT  | yes                | yes          | n/a                    | yes       | n/a             | n/a             |
| GIFI financial statements (`accounting.gifi`)                | coverage + PIT  | yes                | yes          | n/a                    | yes       | n/a             | n/a             |

`Verified` is either `reference model` (20,000-case differential specification) or `coverage + PIT` (differential model
retired after passing >= 95% JaCoCo branch coverage enforced by `tools/check.sh` and PIT mutation testing with zero
uncovered mutants; listed in `src/test/resources/specification/coverage-verified.txt`). `Outside-in audited` means its
statute and form manifests under `tools/citations/manifests/` and structured Scope under `src/main/resources/scope/`
account for every governing provision and line with zero `pending` entries. `Caller-wired` means
`CalculatorWiringRulesTest` has zero `pending` entries for its request fields or seams. `Worked examples`: `yes` where
the calculator's hand-worked cases are its `WorkedExamplesTest` (or `CorporateAttributionCalculatorTest` for corporate
attribution), each asserting the figures its working gives (docs/testing.md, Scenarios), its endpoint keeping the
refusals and a wire-contract snapshot; the TFSA's one worked case is CRA's published example. `yes`: done, with nothing
on the roadmap or in the calculator's own report saying otherwise but what is noted below; `n/a`: nothing exists to meet
it (no form shows the figure, no worked example is published, no election to optimize). Each calculator's own file here
says how its model, forms and scope stand, and docs/performance.md, The budgets, says how the time budgets are kept.
HST's two RC4058 examples (another province's rate) are not codified (docs/designs/other-provinces.md); the OAS recovery
tax example and the personal tax guide examples are codified for 2025 alone (docs/roadmap.md, Annual upkeep). The estate
income tax's coverage gate is on the estate's own classes; its T3 return's lines and schedules are the personal tax
engine's.
