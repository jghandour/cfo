---
title: "Related and associated corporations"
order: 3
operations:
  - corporate-association
  - corporate-association-years
---

Associated corporations share one small business limit (T2 Schedule 23), and the grinds read the group's passive income
and taxable capital. The association calculator (an endpoint and an assistant's tool; no page yet) takes a year of
corporations and who holds their shares: each corporation's share classes (voting or not, common or preferred, a
*specified class* of s. 256(1.1): non-voting, not convertible, a fixed dividend capped at the prescribed rate and
redeemable for what was paid), the shares issued and each share's fair market value (needed on every class: control by
value reads it, so one left out is refused, and nil is read as stated), and each shareholder's shares; the individuals,
with a birth date and parents where a child under 18 holds shares (s. 256(1.3)); and the individuals related by blood,
marriage, common-law partnership or adoption (s. 251(2)(a), (6)). A trust's shares are deemed its beneficiaries' (all of
them where a beneficiary's share is at the trustees' discretion, else their interest's part) and a s. 75(2)
contributor's (s. 256(1.2)(f)); a beneficiary may be an individual, another trust or a corporation of the request, whose
deemed shares pass on to its own shareholders by value. A year can be cut into periods from the day something changes: a
corporation associated at any time in the year is associated for the year (s. 256(1)). Control is over half the votes,
or over half the value of all the shares or of the common shares, counting shares held through other corporations by the
value held of each (s. 256(1.2)). A CCPC can file T2 Schedule 28 (`schedule28Election`, s. 256(2)(b)(ii)) so two other
corporations associated with it alone are deemed not associated with each other for the small business deduction,
deeming its own business limit nil (`businessLimitNil`) while leaving all three associated on Schedule 9 and for other
purposes of the Act. It gives each corporation's Schedule 9 (parent, subsidiary, associated, or related but not
associated, with its shares of each), the individuals and corporations related to it (s. 251(2)), and the associated
groups for s. 125. In the corporate tax calculator, a corporation the only one of its associated group in the request is
associated with corporations it doesn't hold: give its percentage of the group's agreement and, under *outside
associates*, theirs together with their last year's adjusted aggregate investment income and taxable capital; without
its percentage, it takes what theirs leaves where theirs is given, and its business limit is nil where neither is (s.
125(2)). Not covered: what the request can't say (control in fact, rights and options, partnerships as shareholders, a
third corporation that isn't a CCPC and the rest).

## Fields

- `AssociationRequest.year`: The taxation year of the corporations and shareholders; left out, the current year.
- `AssociationRequest.Corporation.schedule28Election`: Whether the corporation files T2 Schedule 28 electing under s.
  256(2)(b)(ii) for two corporations associated through it not to be associated with each other for the small business
  deduction; its own business limit for the year is then deemed nil (`businessLimitNil`), while Act-wide association
  (Schedule 9 and `associatedAtYearEnd`) is unchanged. Left out, false.
- `AssociationRequest.taxYearStart`: The first day of the taxation year (T2 line 060); given with `taxYearEnd` in place
  of the calendar `year`, left out January 1 of `year`.
- `AssociationRequest.taxYearEnd`: The last day of the taxation year (T2 line 061); given with `taxYearStart` in place
  of the calendar `year`, left out December 31 of `year`.
- `AssociationRequest.Individual.birthDate`: The date of birth, for whether they are under 18 at a time in the year (s.
  256(1.3)). Left out, an adult throughout.
- `AssociationRequest.Trust.aroseOnDeathOf`: The individual on whose death the estate or trust arose, where it arose
  only on that death (s. 256(4)(b)); an individual of the request, whose relationships say whom they dealt with at arm's
  length. Two corporations associated only by being controlled by the same trustees, under estates of individuals at
  arm's length, each arising on its creator's death, aren't associated (s. 256(4)). Left out, it didn't arise only on a
  death.
- `AssociationRequest.Period.startDate`: The first day of a period in which nothing changes, running to the next
  period's start (the first on the taxation year's first day).
- `AssociationRequest.Period.trustees`: Each trust's trustees in the period, a trust named at most once; one left out
  has none in it. A trustee who dies is no longer one from the death (s. 104(1) reads the trust to include its
  trustees), so the period from the death's day leaves them out.
- `AssociationRequest.Trustees.trustId`: The trust, one of the request's.
- `AssociationRequest.Trustees.trusteeIds`: The trust's trustees, executors or administrators in the period, each an
  individual of the request: a reference to a trust includes them (s. 104(1)), so the trust's own shares are theirs too,
  owned together where there are several.
