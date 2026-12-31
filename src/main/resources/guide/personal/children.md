---
title: "Child benefits"
order: 5
operations:
  - personal-benefit-child
  - personal-benefit-child-years
---

The child benefits calculator (the `personal-benefit-child` tool and `/api/v1/personal/benefit/child`) works out a
benefit year's (July to June) Canada child benefit, child disability benefit and Ontario child benefit from your and
your spouse's net incomes of the year before, each change of your marital status since, and each child's birth date (and
disability credit), month by month.

Not covered: a benefit year before the first this has the amounts for (the error names it), another province's child
benefit, a move to another province or a second time abroad in a benefit year, the exclusions and facts a plan never
reaches, and citizenship and immigration status.

### Your net income

Line 23600 of the year before the benefit year's July (July 2026 to June 2027 is worked out on 2025). *Your adjusted
income* is that as if nothing were deducted for split income or included for RDSP and UCCB amounts (ITA s. 122.6
"adjusted income"); left empty it is the net income.

### A spouse at the end of that year

A spouse or common-law partner you lived with on December 31 of that year: the benefits are worked out on your two
adjusted incomes together. One you had been living apart from for 90 days because of a breakdown doesn't count.

### Marital status changes

Each time, after that year, you marry or start living common-law, separate (once apart 90 days because of a breakdown,
from the first day apart) or are widowed, as you'd tell CRA on form RC65, with the date the status began, and for a new
spouse their net income of the year before the July. From the month after it, to June, the benefits are worked out on
your own net income alone after a separation or a death, or on your adjusted income and your new spouse's after a union
(ITA s. 122.62(5) to (8) and matching provincial rules); a change before July counts only until that June, so from July
your spouse is again whoever it was on December 31. Being divorced or single after a separation changes nothing here.

### Left Canada on, back in Canada on

The day you left Canada to live abroad, and the day you came back. Only a resident of Canada is paid the benefits for a
child (ITA s. 122.6 "eligible individual" (c)), so a month you begin abroad pays nothing, Ontario's included: leaving or
coming back during a month counts from the next. Having come to Canada during or after the year the incomes are from,
give any day before the benefit year as the day you left. A net income for a year lived abroad, in all or part, is what
it would have been had the person lived in Canada all year (ITA s. 122.61(3)): yours, and a spouse's who lives abroad
(CRA's form CTB9). Leave the days empty if you lived in Canada throughout.

### Yours in

The runs of months you care for a child, each from one month to another, where someone else (the other parent) does in
some months: a month's benefits are those of whoever cares for the child at its beginning. A run's *to* left empty has
no end. With no run, the child is yours in every month, from the month after its birth to its 18th birthday.

### Shared custody

The runs of months you and the child's other parent live apart and the child lives with each of you at least
{source "ITA s. 122.6 \"shared-custody parent\" (b)": 40%} of the time, or about equally (a shared-custody parent, ITA
s. 122.6), at their beginning: each of you is then paid half of what you'd get with the child full time, worked out with
your other children and without the shared one (s. 122.61(1.1) and matching provincial rules). A custody that stops and
starts again is a run each time; a run's *to* left empty has no end, and a run may start before the benefit year. None:
not shared.

### Died

The day a child died, if one has. The month of death is paid as usual; the six months after it are paid for the child as
though it were alive, at the rate for the age it would have had and with its disability benefit, until it would have
turned 18 (ITA s. 122.62(9) to (12) and matching provincial rules), to whoever was its eligible individual (the parent
it lived with, or each shared-custody parent) immediately before the death, while they live in Canada. No one shares
custody of a child who has died, so each parent who shared it is paid its full amount for those months. *Yours
immediately before the death*: whether you were then the child's eligible individual, where that differs from the start
of the month it died in (you took the child in, or it left you, between the 1st and the death); empty, as at the start
of that month.

### Paid on an earlier assessment

Optional, for a base year that has been reassessed: the last month paid (*Paid through*, as YYYY-MM, a month of the
benefit year) and what the earlier assessment paid of each benefit for the benefit year's months up to it, from your
notice of redetermination. The result then shows what is overpaid: what was paid less what those months now pay on the
new income. The federal benefits' is owed to the Receiver General from the day it was refunded, without interest (ITA s.
160.1(1)); Ontario's is repaid unless the total is {ref benefits/child/{year}/on.json:repaymentThreshold as=dollars} or
less under provincial tax law. A negative amount is what is owed to you. The plan leaves it empty, the year as first
paid, and works out a reworked base year's overpayment itself (its year's overpayments).

## Fields

- `ChildBenefitCalculator.ChildBenefitRequest.benefitYear`: the benefit year, named by the year its July is in; the year
  the current month is in when empty.
- `ChildBenefitCalculator.ChildBenefitRequest.inflationRate`: the yearly growth of the amounts and thresholds for a
  benefit year past the reference data; nil when empty.
- `ChildBenefitCalculator.ChildBenefitRequest.leftCanada`: the day the recipient left Canada to live abroad; the months
  after it, until they return, pay nothing. Empty: resident throughout.
- `ChildBenefitCalculator.ChildBenefitRequest.returnedToCanada`: the day the recipient came back to live in Canada after
  leaving; empty: not back.
- `ChildBenefitCalculator.ChildBenefitRequest.Child.disabilityTaxCredit`: whether the child is eligible for the
  disability tax credit (form T2201) for every year the benefit year reaches, which adds the child disability benefit.
- `ChildBenefitCalculator.ChildBenefitRequest.Child.disabilityTaxCreditYears`: the taxation years the child is eligible
  for the disability tax credit, where not both the benefit year reaches (a T2201 approved from a January, say): a
  month's child disability benefit reads the year it is in. Empty: as the disability tax credit above; not with it.
- `ChildBenefitCalculator.ChildBenefitRequest.Child.died`: the day the child died; the six months after its month are
  paid for it as if alive, to its eligible individual immediately before the death. Empty: alive.
- `ChildBenefitCalculator.ChildBenefitRequest.Child.eligibleImmediatelyBeforeDeath`: whether the recipient was the
  child's eligible individual immediately before its death; empty, as at the start of the death's month. Only with died.
- `ChildBenefitCalculator.Refunded.through`: the last month paid on the earlier assessment.
- `ChildBenefitCalculator.Refunded.provincialChildBenefit`: what the earlier assessment paid of the province's child
  benefit for those months, repayable by the province's own Act.
