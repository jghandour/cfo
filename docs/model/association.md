# Related and associated corporations

## Scope

- Covered: one taxation year of corporations and their shareholders (`POST /api/v1/corporate/association`,
  `corporate-association` tool; no page) — associated corporations and groups (ITA s. 256(1), (2), (4), including
  Schedule 28 third-corporation elections under s. 256(2)(b)(ii)), related corporations, trusts, and individuals (s.
  251(2), (3)), non-arm's-length persons (s. 251(1), 248(25)), affiliated persons (s. 251.1), `associatedAtYearEnd`,
  `businessLimitNil`, and T2 Schedule 9. Reads no tax tables, so it answers any year.
- Not covered: docs/model/README.md, Scope.

## Sources

- Income Tax Act ss. 104(1), 251, 251.1, 256; Interpretation Act s. 33(2) (`src/test/resources/law/`).
- T2 Schedule 9 (T2 SCH 9 (11)); Guide T4012 (2025) six conditions for association; CRA Interpretation Bulletin IT-64R4
  (Consolidated, archived) and Income Tax Folio S1-F5-C1 (`src/test/resources/forms/`).

## How it works

- The request takes a taxation year's days (`taxYearStart`, `taxYearEnd`; T2 lines 060, 061; left out, the calendar
  `year`), none longer than 53 weeks (s. 249.1(1)(a)): s. 256(1)'s "at any time in the year" is over those days.
- Periods: the year is split into periods from each `startDate` (the first on the taxation year's first day) within
  which holdings, trustees, and relationships are constant; a corporation absent from a period does not exist then.
- Shares and look-through: each class carries voting, common, and specified-class flags (s. 256(1.1)), issued count, and
  FMV per share (valued as non-voting, s. 256(1.2)(g)). Specified-class shares are ignored for s. 256(1.2) (s.
  256(1.6)(b)). Corporate-owned shares are deemed owned by the holding corporation's shareholders in proportion to share
  FMV, tier by tier (s. 256(1.2)(d)). Unplaced issued shares are treated as held at arm's length.
- Trusts and beneficiaries (s. 256(1.2)(f)): a trust is a person/individual (s. 104(2)). Discretionary beneficiaries
  (`discretionary`, default true) and s. 75(2) contributors (`contributorIds`) are each deemed to own 100% of the
  trust's shares ((ii), (iv)); non-discretionary beneficiaries own their `interestValue` share ((iii), defaulting to
  equal shares of the remainder). Group holdings count each share once. Nested trusts (e.g., an heir's estate as
  beneficiary) cascade tier by tier (cycles refused). A beneficiary may be a corporation of the request: the shares
  deemed its are deemed its shareholders' by value in turn ((d)), tier by tier, counting for votes, value ((c)), and the
  25% tests (as well as through s. 256(6.1) for those controlling it). Deeming applies to s. 256(1.3) minor shares as
  well, but not to s. 251 relationships or Schedule 9 parent/subsidiary codes.
- Trustees (s. 104(1)) and s. 256(4) saving: a trust's own shares (not deemed shares) are also treated as owned by its
  `trusteeIds` (co-trustees together) for ss. 256 and 251 (not s. 251.1, per s. 251.1(4)(c)), by period so deceased
  trustees drop out. Under s. 256(4), two corporations associated solely because the same trustee(s) control both are
  not associated if the trusts/estates arose only on the death of their creators (`aroseOnDeathOf`) and those creators
  dealt at arm's length (not related under s. 251(1)(a)).
- Control and association (s. 256): control is >50% of votes (including votes of controlled corporations, s. 256(6.1))
  or >50% of total FMV or common FMV (s. 256(1.2)(c)), by a person or a group in respect of the corporation (s.
  256(1.2)(a), (b)). At each period, s. 256(1)(a)–(e) is tested with self-relation (s. 256(1.5)) and minor-child deeming
  to a parent controlling the other corporation (s. 256(1.3), unless in `independentlyManagedCorporationIds`), followed
  by s. 256(2) third-corporation association. Act-wide association closes over every third corporation (s. 256(2)(a)),
  feeding `associated`, `schedule9`, and `associatedAtYearEnd` (the end of the request's taxation year alone, used by
  HST quick method, Streamlined Accounting Regs s. 2(3)(b)). For s. 125, an electing CCPC (`schedule28Election`, T2
  Schedule 28 under s. 256(2)(b)(ii)) remains directly associated with both sides while stopping transitive association
  through itself; if at any period it is directly associated with two corporations not directly associated with each
  other, its `businessLimitNil` is true for the year. `associatedGroups` reports the maximal cliques of corporations
  mutually associated for s. 125 in the year (a corporation can appear in two groups if association changes mid-year or
  a third corporation elects).
- Related persons (s. 251): individuals related by blood, marriage, common-law partnership, or adoption
  (`relatedIndividuals`, also consumed by TOSI as source individuals); corporations and their voting controllers or
  related controlling groups (s. 251(2)(b)); pairs of corporations under s. 251(2)(c)(i)–(vi) to a fixed point; then s.
  251(3) once, followed by s. 251(2) again. Returns `relatedIndividuals`, `relatedCorporations`, and `relatedTrusts`.
- Not at arm's length (s. 251(1)): `notAtArmsLengthPersons` starts from each corporation's related persons ((a)) and
  closes over personal trusts in which any of them is beneficially interested directly or through other trusts ((b), s.
  248(25)(a)).
- Schedule 9: lists every corporation related or associated at any time in the year with the first applicable code
  (parent, subsidiary, associated, related) and year-end common/preferred share percentages.
- Affiliated persons (s. 251.1, evaluated at the last period): spouses (a); a corporation and each controlling person or
  member of a minimal controlling affiliated group (`controlledBy`, voting control only, no s. 256(1.2) deeming) and
  their spouses (b); two corporations controlled by persons or minimal groups whose members are affiliated (c); trusts
  and their majority-interest beneficiaries (discretionary beneficiaries deemed 100% under (4)(d)(i)) and affiliates
  without (g) (g); and two trusts with affiliated contributors (connected individuals deemed affiliated under
  (4)(d)(iv)) and affiliated majority-interest beneficiaries or groups (h); iterated to a fixed point.

## Readings

- Share values: s. 256(1.2)(c) deems control by the fair market value of the shares owned (of all the shares, or of the
  common shares) and (d) reaches through a holding corporation by value, so every class's `fairMarketValuePerShare` is
  required (refused on `periods[i].corporations[j].shareClasses[k].fairMarketValuePerShare`); a value of nil stands as
  stated, never one left out. Not taken: a value left out read as nil, which decides (c) on a figure nobody gave.
- Minimal controlling groups (ss. 251.1(1)(b)(ii), (c)(ii)–(iii), 251(2)): an unrelated controlling group (and for s.
  251.1(1)(b)(ii), an affiliated group in `controlledBy`) excludes redundant members whose votes are unnecessary for
  control (by analogy with s. 251.1(3) majority-interest groups and *Silicon Graphics*, 2002 FCA 260), preventing any
  common minority shareholder from affiliating unrelated corporations. Minimal groups are assumed to act in concert.
- Spouses controlling separate corporations: two spouses each controlling their own corporation without owning shares of
  the other's are not associated under s. 256(1)(b) or (e) — s. 256(1.2)(a) defines a group "in respect of a
  corporation" as persons each owning shares of *that* corporation (IT-64R4 ¶24, ¶26), so only (c) and (d) (with their
  25% cross-ownership test excluding specified classes) apply.
- Self-relation (ss. 251(5)(c), 256(1.5)): applies when a person owns shares of both corporations (directly for s. 251;
  directly or via s. 256(1.2)(d) for s. 256).
- s. 251(3) is not applied to its own results (Folio S1-F5-C1 ¶1.21, Example 5), but its deemed relations feed a second
  pass of s. 251(2).
- s. 256(4) co-trustees and "by reason of": singular includes plural (Interpretation Act s. 33(2)). The saving applies
  only where the trustees' qualifying estates/trusts control each corporation and removing those trusts' shares from
  *either* corporation alone (tested one side at a time) breaks association; any other association ground or s. 256(2)
  chain still stands.
- s. 256(1.3) parent is taken directly from the request's `parentIds`.
- A parent deemed a minor's shares (s. 256(1.3)) is, for whether that corporation is associated, its shareholder for s.
  256(1.2)(d) too: the shares deemed that corporation's (a trust's whose beneficiary it is) are deemed the parent's by
  the value of the child's shares of it (a trust holding 30 of X's 100 shares, H its beneficiary, all of H held by Sam,
  12: for H and X, Sam's parent Alex owns 30 of X besides his own).
- s. 256(1.2) applies "for the purposes of ... 256(1.3)", so the shares (1.2) deems a minor's (through the corporations
  the child holds, (d), or through a trust's corporate beneficiary, (f) then (d)) are shares "owned by a child": for
  whether x is associated with y, the parent controlling the other owns of x all the child owns or is deemed to own,
  unless the child manages x (Sam, 12, managing H, holds all of H, which holds 60 of X's 100 shares; Alex, his parent,
  holds all of Y: for X and Y those 60 are Alex's, so Alex controls both, (1)(b), and H is associated with Y through X,
  (2)). They count for votes, value ((c)), and the 25% tests, as for (d) generally.
- A trust holding its corporate beneficiary's shares (s. 256(1.2)(d), (f)): the shares deemed the beneficiary's are
  deemed by (d) its shareholders', the trust among them, and by (f) the trust's beneficiaries' again: the same shares
  deemed owned by those already deemed to own them. Who owns what is settled at the first repeat (the least fixed
  point), never refused: a party the deeming has already passed through is left out (`AssociationWorkedExamplesTest`, a
  trust holding its corporate beneficiary: a 30% fixed interest stays 30%, not the 100% the endless series would give).
  The path is that of one trust's holding of one corporation's shares, from that corporation and the trust: the
  corporation counts as passed through from the start, as (d) passes on shares owned by "another corporation", so its
  shares deemed its own go no further; a corporation above it in the holdings followed to reach the trust (one holding
  its shares) is not on it, and met again as a deemed owner of the trust's shares, another corporation's, passes them on
  to its shareholders (a corporation holding 40% of K, K the beneficiary of the trust holding all of H, H holding 40% of
  K: the corporation owns 40 + 16 of K's 100 and controls it, s. 256(1.2)(c)). A trust met again goes no further, but
  its trustees, who own its holding as the trust's property (s. 104(1)), not what (f) deems it, aren't on the path: they
  are the holding corporation's shareholders for (d) and own their part of the shares it passes on (a trust, Sam its
  trustee, holding all of H, its discretionary beneficiary, and deemed by (f)(ii) another trust's shares of X: H is
  deemed them, and Sam, H's shareholder, owns them).

## Conventions

- Unvalued non-discretionary trust beneficiaries (`interestValue` omitted) split the remaining share equally so total
  beneficial interests stay at 100%.
- Schedule 9 "parent" and "subsidiary" codes (undefined by the form or Act) follow s. 256(1)(a) control; share
  percentages are of issued shares of that kind at year-end (nil if dissolved), to 16 decimals.
- Next-year group and payroll associates (`Associations.nextYearGroupOf`, `nextYearAssociatesOf`, for s. 125(5.1) and
  Reg. 108(1.2)) use the corporation's next taxation year's holdings with the values known as this year starts so the
  current year can file without circularity; when next year runs, its own groups are recomputed from its own values.

## In the projection

- `planning.corporation.model.Associations` queries the calculator once per taxation year asked of it, for the
  corporations active in it (excluding those closed or wound up before its first day): a question about a corporation's
  year (its group, its associates, at its year end too, next year's, its persons not at arm's length) by its own
  taxation year's days (s. 256(1): "in a taxation year if, at any time in the year"), corporations sharing a year
  sharing one request; one about a calendar year (TOSI, attributions, affiliation, a day's holdings, the EHT) by the
  calendar year. A year other than the calendar year's request gives its `taxYearStart` and `taxYearEnd`, its periods
  from its first day, who is related as on its last day or, where earlier, the day of the first death in it, the one who
  dies alive on it (s. 256(1)'s "at any time in the year": a spouse who dies in the year is still one, as the calendar
  year's request has it, related as at its end with one who dies in it alive, which that day's reading gives exactly for
  the calendar year, the plan's deaths being on December 31), and its trusts' beneficiaries those of the calendar year
  it ends in. Two answers are never combined: a corporation associated with another over its own year and not over the
  other's is associated in its year alone (docs/model/corporations.md, The corporation and its year, for the business
  limit's agreement). Deaths occur on December 31 and split a period from that day so the heir or estate holds the
  shares at year-end (`associatedAtYearEnd`), with simultaneous deaths following provincial succession law (Ontario SLRA
  s. 55(1); docs/model/estates.md) and gift-over beneficiaries (`giftOverBeneficiaries`, `outsidePeople` with
  `relatedPersonIds`) populating the estate's beneficiaries when no plan heir takes.
- Trust and estate trustees follow `trusteeIds` / `estateTrusteeIds` by period; when the last trustee dies, provincial
  trustee law applies (`ProvincialTrustees`: Ontario Trustee Act s. 3(2) passes powers to the last trustee's estate
  trustees unless `newTrusteeIds` / `newEstateTrusteeIds` are named, taking effect immediately on death; omitted wills
  or outside trustees leave no acting trustee).
- Estate freezes (from the first January 1 on or after the freeze date) replace freezors' growth shares with a frozen
  preferred class (`freeze-frozen`, voting unless `nonVoting`, specified class if `specifiedClassTerms` qualify) and a
  new voting common class (`freeze-new`). Preferred classes are voting unless `nonVoting`, and specified classes when
  `specifiedClassTerms` meet s. 256(1.1) (using `reference/tax/prescribed-rates.json` on `issueDate`, refused before
  2006 and holding the last stored rate beyond).
- Share values (for ss. 256(1.2)(c)–(d), 186(4)(b), and TOSI) come from the wind-up values at the last December 31
  before the year's first day (`YearEndValues`; one day, the household's year end, for corporations of every year end, a
  planner's convention), or opening asset values (tier by tier, respecting opening freezes) where that is before the
  plan's first year. For a year ending on another day those values are older than any time in the year that s. 256(1)
  tests (for a June 30 year, the December 31 six months before its first day), and the December 31 inside the year is
  passed over: the plan works such a year's group from its first day, in step with the household's year (its draws and
  quotes in the calendar year it starts in, docs/architecture.md, The CDA in step), before that December 31's values
  exist, and one set of values for the whole year keeps its group the same from its first day to its close. The distance
  is the growth of half a year or more: a share's value moves its holder's part only where a class is worth more or less
  than another share (a fixed-value class, a freeze's frozen shares).
- Associated groups combine calculated associations with declared `associatedGroup` (closed transitively under s.
  256(2)) for corporate tax, payroll Reg. 108(1.2), EHT, and HST quick method (docs/model/corporations.md,
  docs/model/hst.md, docs/model/trusts.md, docs/model/shares-at-death.md).

## Verification

- Meets docs/model/README.md, How each calculator is verified (retired differential reference model; verified by at
  least 95% JaCoCo branch coverage enforced by `tools/check.sh`, PIT mutation testing, and non-Spring unit/example
  suites).
- Published examples and worked cases: CRA published examples (`AssociationPublishedExamplesTest`), Guide T4012's six
  conditions for association, IT-64R4 ¶32's trust control example, s. 256(4) trustee saving, and Schedule 28 s.
  256(2)(b)(ii) elections (`AssociationRulesAndValidationTest`, `Schedule28ElectionTest`, the election read from JSON);
  whole cases worked by hand from the law (`AssociationWorkedExamplesTest`), with validator refusals tested in
  `AssociationRulesAndValidationTest` while the endpoint keeps a representative `invalid-*` scenario for the 400
  response's shape. The tests share `AssociationTestUtils`: the calculator and normalizer wired without Spring and a
  request builder.
