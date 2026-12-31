---
title: "Life insurance"
order: 12
---

On the **Insurance** view (an optional Plan module), each policy: term or permanent (whole or universal life), who's
insured, who owns it and pays the premiums (a person or a corporation), who receives the benefit (empty: the owner), the
death benefit, the premium and its frequency, when it started, and the term (term) or years of premiums (permanent;
empty for life). Don't also enter the premium as an expense. A corporation paying the premiums on a policy for a person
(its benefit not its own) gives the insured a taxable benefit of the premiums each year (s. 15(1)). If the policy still
covers the insured at their death, the benefit is paid tax-free when the insurer pays the claim: *claim paid (days after
the death)*, from the insurer's claims practice (empty: on the death). A corporation receiving it adds the benefit less
the policy's cost base (ACB, from the insurer) to its capital dividend account on that day, so a claim paid after
December 31 (the plan's deaths and its corporations' year ends are on it) is a credit of the next year (s. 89(1)(d):
proceeds received in the period). A claim paid after the plan's end is taken as paid on its last day; one paid to a
corporation the estate winds up later than the day after is received in the corporations' run on to the wind-up, the day
before it at the latest; one paid to a corporation that redeems an earlier estate's shares, on that estate's death, the
day before the redemption at the latest. The insured's shares of a corporation are taxed at their death on what they
were worth just before it, with the corporation's policy at its cash surrender value, not its benefit (s. 70(5.3)); the
benefit then reaches the estate as a capital dividend as far as the CDA goes. A holder's shares take a corporation's
policy on someone at arm's length with them (not related at the death or when the policy was issued) at its *fair market
value* instead (s. 70(5)(a)), from an appraisal; empty, its cash surrender value then (a convention: figure the plan
has). It's never taken below its cash surrender value then, what surrendering it pays. A permanent policy's *values by
policy year*, from the insurer's illustration, give its cash surrender value and ACB at the end of each policy year (1
for the year from its start; an empty ACB is the policy's): at a death the last policy year ended counts. Without them a
corporation's permanent policy has no cash value, with a warning. Its cash value counts at a death (the insured's, or a
related holder's) and, for a corporation's policy still in force then, at the estate's wind-up, which disposes of it at
its value then; its growth isn't modelled. A policy's *quotes*, other death benefits with their premiums from a broker,
are what Optimize tries for its amount; without them it tries half, one and a half and twice the benefit, the premium in
proportion (an insurer prices close to a rate per thousand of coverage; a guess until quoted, and marked so).

## Fields

- `TermPolicy.ownerId`: who owns it and pays its premiums, a person or a corporation. A corporation that closes into a
  sole corporate holder while the policy is in force passes it in kind to its parent (ITA s. 88(1)(a)(iii)); closing
  without a sole corporate holder while in force is refused.
- `TermPolicy.beneficiaryId`: who receives the death benefit (one, named revocably); empty, the owner. A corporation an
  estate has wound up before the insured dies can't receive it: the province's insurance law pays it to the policy's
  owner, or to their estate where they died first, with a warning (BENEFICIARY_WOUND_UP).
- `TermPolicy.deathBenefit`: the death benefit, nominal and tax-free to the beneficiary.
- `TermPolicy.premium`: the premium paid each period.
- `TermPolicy.premiumFrequency`: how often the premium is paid.
- `TermPolicy.startDate`: the day it started; premiums before the plan's start are history.
- `TermPolicy.termYears`: the years it lasts; empty, for life.
- `TermPolicy.adjustedCostBase`: its adjusted cost base: at death a corporation beneficiary adds the benefit less this
  to its capital dividend account.
- `TermPolicy.fairMarketValue`: a corporation's policy's fair market value immediately before a holder's death, where
  its insured is at arm's length with them (s. 70(5)(a)); empty, its cash surrender value then.
- `TermPolicy.claimPaidDaysAfterDeath`: the days after the death the insurer pays the claim, the benefit received then.
- `WholeLifePolicy.ownerId`: who owns it and pays its premiums, a person or a corporation. A corporation that closes
  into a sole corporate holder while the policy is in force passes it in kind to its parent (ITA s. 88(1)(a)(iii));
  closing without a sole corporate holder while in force is refused.
- `WholeLifePolicy.beneficiaryId`: who receives the death benefit (one, named revocably); empty, the owner. A
  corporation an estate has wound up before the insured dies can't receive it: the province's insurance law pays it to
  the policy's owner, or to their estate where they died first, with a warning (BENEFICIARY_WOUND_UP).
- `WholeLifePolicy.deathBenefit`: the death benefit, nominal and tax-free to the beneficiary.
- `WholeLifePolicy.premium`: the premium paid each period.
- `WholeLifePolicy.premiumFrequency`: how often the premium is paid.
- `WholeLifePolicy.startDate`: the day it started; premiums before the plan's start are history.
- `WholeLifePolicy.premiumYears`: the years premiums are paid; empty, for life.
- `WholeLifePolicy.adjustedCostBase`: its adjusted cost base: at death a corporation beneficiary adds the benefit less
  this to its capital dividend account; a corporation's policy is valued in its shares at a holder's death at its cash
  surrender value, the excess over this the corporation's income then (ITA s. 148(7), (1)).
- `WholeLifePolicy.fairMarketValue`: a corporation's policy's fair market value immediately before a holder's death,
  where its insured is at arm's length with them (s. 70(5)(a)); empty, its cash surrender value then.
- `WholeLifePolicy.claimPaidDaysAfterDeath`: the days after the death the insurer pays the claim.
- `UniversalLifePolicy.ownerId`: who owns it and pays its premiums, a person or a corporation. A corporation that closes
  into a sole corporate holder while the policy is in force passes it in kind to its parent (ITA s. 88(1)(a)(iii));
  closing without a sole corporate holder while in force is refused.
- `UniversalLifePolicy.beneficiaryId`: who receives the death benefit (one, named revocably); empty, the owner. A
  corporation an estate has wound up before the insured dies can't receive it: the province's insurance law pays it to
  the policy's owner, or to their estate where they died first, with a warning (BENEFICIARY_WOUND_UP).
- `UniversalLifePolicy.deathBenefit`: the death benefit, nominal and tax-free to the beneficiary.
- `UniversalLifePolicy.premium`: the premium paid each period.
- `UniversalLifePolicy.premiumFrequency`: how often the premium is paid.
- `UniversalLifePolicy.startDate`: the day it started; premiums before the plan's start are history.
- `UniversalLifePolicy.premiumYears`: the years premiums are paid; empty, for life.
- `UniversalLifePolicy.adjustedCostBase`: its adjusted cost base: at death a corporation beneficiary adds the benefit
  less this to its capital dividend account; a corporation's policy is valued in its shares at a holder's death at its
  cash surrender value, the excess over this the corporation's income then (ITA s. 148(7), (1)).
- `UniversalLifePolicy.fairMarketValue`: a corporation's policy's fair market value immediately before a holder's death,
  where its insured is at arm's length with them (s. 70(5)(a)); empty, its cash surrender value then.
- `UniversalLifePolicy.claimPaidDaysAfterDeath`: the days after the death the insurer pays the claim.
- `PermanentPolicy.PolicyYear.yearsInForce`: the years in force when the policy year ends: 1 for the year from the start
  date.
- `PermanentPolicy.PolicyYear.cashSurrenderValue`: its cash surrender value at the end of that policy year, from the
  insurer's illustration; counted only at the insured's death.
- `PermanentPolicy.PolicyYear.adjustedCostBase`: its adjusted cost base at the end of that policy year; empty, the
  policy's.
- `LifeInsurancePolicy.Quote.deathBenefit`: the death benefit of another quote, from a broker.
- `LifeInsurancePolicy.Quote.premium`: the premium of that quote.
