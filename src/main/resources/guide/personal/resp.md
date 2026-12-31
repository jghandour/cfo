---
title: "RESP"
order: 10
operations:
  - personal-registered-resp
  - personal-registered-resp-years
---

The RESP calculator works out one beneficiary's Registered Education Savings Plan year: Basic and Additional Canada
Education Savings Grant (CESG), Canada Learning Bond (CLB), provincial grants, Educational Assistance Payment (EAP)
apportionment and grant repayments, Part X.4 monthly excess contribution tax (Form T1E-OVP), and Part X.5 additional tax
on Accumulated Income Payments (Form T1172, T1 line 41800).

- *Contribution limits*: lifetime limit of {ref registered/resp.json:rules.lifetimeContributionLimit as=dollars} per
  beneficiary with no annual limit; contributions above the lifetime limit attract a
  {ref registered/resp.json:rules.overContributionTaxPerMonthRate as=percent} monthly tax on Form T1E-OVP.
- *Basic and Additional CESG*: {ref registered/resp.json:rules.basicCesgRate as=percent} Basic CESG up to
  {ref registered/resp.json:rules.annualBasicCesgRoom as=dollars} of new grant room each year (carrying forward up to
  {ref registered/resp.json:rules.annualBasicCesgMax as=dollars} a year) through the year the beneficiary turns 17, plus
  Additional CESG based on adjusted family income, up to the {ref registered/resp.json:rules.lifetimeCesgMax as=dollars}
  lifetime CESG cap.
- *Canada Learning Bond*: {ref registered/resp.json:rules.clbFirstYearAmount as=dollars} for the first eligible benefit
  year and {ref registered/resp.json:rules.clbSubsequentYearAmount as=dollars} for each subsequent eligible year up to
  {ref registered/resp.json:rules.clbLifetimeMax as=dollars} lifetime.
- *EAPs and AIPs*: EAPs are apportioned across CLB, CESG, provincial grants, and accumulated income (T4A box 042); AIPs
  (T4A box 040) are subject to the {ref registered/resp.json:rules.aipAdditionalTaxRate as=percent} Part X.5 additional
  tax on Form T1172 unless reduced by an eligible RRSP rollover (up to
  {ref registered/resp.json:rules.aipRrspRolloverLifetimeMax as=dollars} lifetime).

Not covered: a transfer between plans, a beneficiary replaced, a rollover to an RDSP, a change of residence during the
year, and provinces other than Ontario.

## Fields

- `RespCalculator.RespRequest.year`: the calendar year to calculate; the current year when empty.
- `RespCalculator.RespRequest.province`: the beneficiary's province of residence for provincial grants.
- `RespCalculator.RespRequest.birthDate`: the beneficiary's birth date, setting CESG and CLB age eligibility.
- `RespCalculator.RespRequest.residentInCanada`: whether the beneficiary is resident in Canada.
- `RespCalculator.RespRequest.planOpenedYear`: the calendar year the RESP was opened; sets the contribution and
  termination deadlines.
- `RespCalculator.RespRequest.specifiedPlan`: true for a non-family RESP for a beneficiary eligible for the disability
  tax credit (extends contribution and termination deadlines).
- `RespCalculator.RespRequest.siblingsOnly`: true when the RESP has one beneficiary or all beneficiaries are siblings
  (required for Additional CESG and CLB).
- `RespCalculator.RespRequest.adjustedFamilyIncome`: the adjusted family income the Canada child benefit used for
  January of the year (for a child born in the year, the first month the benefit was set; for one born in December,
  January of the next year), from the benefit notice: it sets the Additional CESG's rate and the learning bond.
- `RespCalculator.RespRequest.benefitYearAdjustedFamilyIncome`: the adjusted family income the Canada child benefit uses
  from July of the year (the benefit year the learning bond is paid for), from the benefit notice. Left out, the January
  income.
- `RespCalculator.RespRequest.qualifiedDependants`: number of qualified dependants in the family for the CLB income
  threshold.
- `RespCalculator.RespRequest.priorLifetimeContributions`: cumulative RESP contributions made for the beneficiary in all
  prior years, by every subscriber into every plan (not reduced by withdrawals).
- `RespCalculator.RespRequest.priorYearEndExcess`: excess contributions remaining at the end of the preceding year.
- `RespCalculator.RespRequest.priorUnusedCesgRoom`: unused Basic CESG room carried forward from prior years.
- `RespCalculator.RespRequest.priorLifetimeCesg`: total CESG (Basic and Additional) paid in all prior years.
- `RespCalculator.RespRequest.priorLifetimeClb`: total Canada Learning Bond paid in all prior years.
- `RespCalculator.RespRequest.priorLifetimeProvincialGrants`: total provincial RESP grants paid in all prior years.
- `RespCalculator.RespRequest.contributionsBeforeYearOf16NotWithdrawn`: the contributions made before the year the
  beneficiary turns 16 and not withdrawn, at the start of the year; in the years of 16 and 17 a contribution earns a
  grant only where these are {ref registered/resp.json:rules.age16And17MinCumulative as=dollars} or more, or four
  earlier years had {ref registered/resp.json:rules.age16And17MinAnnual as=dollars} each. Never more than the prior
  lifetime contributions. Required in the years the beneficiary turns 16 and 17; unused in the others.
- `RespCalculator.RespRequest.assistedContributionsWithdrawnInTwoPrecedingYears`: true when contributions that earned a
  grant were taken back out in either of the last two years while no beneficiary was eligible for an EAP (other than an
  excess of {ref registered/resp.json:rules.noGrantRepaymentExcessCap as=dollars} or less withdrawn): no Additional CESG
  is paid this year.
- `RespCalculator.RespRequest.otherAssistedContributionsWithdrawalDate`: the first day this year that contributions
  which earned a grant were taken back out of another RESP of the beneficiary's, on the same terms (no beneficiary of
  that plan eligible for an EAP, not a transfer to another RESP, not an excess of
  {ref registered/resp.json:rules.noGrantRepaymentExcessCap as=dollars} or less withdrawn): no Additional CESG is paid
  on this plan's contributions from that day. Left out, none.
- `RespCalculator.RespRequest.yearsWithMin100BeforeAge16`: number of years before the year the beneficiary turns 16 with
  at least {ref registered/resp.json:rules.age16And17MinAnnual as=dollars} of the year's own contributions made and not
  withdrawn (for the age 16/17 rule). Required in the years the beneficiary turns 16 and 17; before them, left out,
  none.
- `RespCalculator.RespRequest.includeClbAdminFee`: whether to include the first-year CLB administrative fee.
- `RespCalculator.RespRequest.clbDesignatedPlan`: whether this is the plan named on the Canada Learning Bond application
  (form ESDC SDE 0093) to receive the beneficiary's bonds. Only one plan at a time receives them: for any other plan of
  the beneficiary's, untick it and no bond is paid into it. Left out, this plan receives them.
- `RespCalculator.RespRequest.grantAccountBalance`: opening CESG balance in the RESP for EAP apportionment and
  repayments.
- `RespCalculator.RespRequest.clbAccountBalance`: opening CLB balance in the RESP for EAP apportionment.
- `RespCalculator.RespRequest.provincialGrantBalance`: opening provincial grant balance in the RESP for EAP
  apportionment.
- `RespCalculator.RespRequest.accumulatedIncomeBalance`: opening accumulated income balance in the RESP for EAP
  apportionment.
- `RespCalculator.RespRequest.assistedContributionsBalance`: opening balance of assisted contributions in the RESP for
  grant repayment on non-educational withdrawals.
- `RespCalculator.RespRequest.priorEapCesg`: total CESG already received in prior EAPs by this beneficiary.
- `RespCalculator.RespRequest.beneficiaryEligibleForEap`: whether a beneficiary in the RESP is currently eligible for an
  EAP; where none is, every refund of contributions that takes contributions that earned a grant repays part of the
  grant, whatever its type.
- `RespCalculator.RespRequest.eligibleForAipRrspRollover`: whether the subscriber qualifies under Form T1172 Part A to
  reduce AIP additional tax with RRSP contributions.
- `RespCalculator.RespRequest.aipRrspRolloverDeducted`: RRSP contributions deducted on line 20800 to offset AIP
  additional tax (Form T1172 line 2).
- `RespCalculator.RespRequest.priorAipRrspReductionsUsed`: prior lifetime RRSP reductions used on Form T1172 (line 5).
- `RespCalculator.RespRequest.prices`: inflation index for projecting income thresholds beyond the last published year.
- `RespCalculator.RespRequest.Contribution.date`: the date of the contribution, in the year.
- `RespCalculator.RespRequest.Contribution.amount`: the contribution amount.
- `RespCalculator.RespRequest.otherContributions`: the year's contributions for the beneficiary outside this plan's own
  (Form T1E-OVP Part 1, Section C): those into other plans, another subscriber's or your own (this plan's are all in
  contributions, taken as yours). They count toward the
  {ref registered/resp.json:rules.lifetimeContributionLimit as=dollars} lifetime limit, a contribution's grant (none
  where it and every contribution made by the end of its day pass the limit), the excess and your share of it, and the
  year's {ref registered/resp.json:rules.age16And17MinAnnual as=dollars} (less what the other plans' refunds below
  return of the year's); they earn no grant here.
- `RespCalculator.RespRequest.OtherContribution.date`: the day it was made, in the year.
- `RespCalculator.RespRequest.OtherContribution.amount`: the amount contributed.
- `RespCalculator.RespRequest.OtherContribution.basicCesg`: the CES grant paid on it in its own plan, from that plan's
  statement: it takes from the beneficiary's grant for the year, counted before this plan's grant of the same day (it
  was paid in full, so it came first). No more than the Act can pay on it:
  {ref registered/resp.json:rules.basicCesgRate as=percent} of it, at most
  {ref registered/resp.json:rules.annualBasicCesgMax as=dollars}.
- `RespCalculator.RespRequest.OtherContribution.additionalCesg`: the additional CES grant paid on it in its own plan; no
  more than {ref registered/resp.json:rules.additionalCesgTier1Rate as=percent} of it, at most
  {ref registered/resp.json:rules.additionalCesgTier1Max as=dollars}.
- `RespCalculator.RespRequest.OtherContribution.bySubscriber`: you made it, into another plan (T1E-OVP Part 3 line 4);
  otherwise another subscriber did (line 5). Your share of the excess is your contributions over everyone's.
- `RespCalculator.RespRequest.otherRefundsOfPayments`: the year's withdrawals of contributions for the beneficiary from
  their other plans, from those plans' statements. What one returns of the year's own contributions doesn't count toward
  the year's {ref registered/resp.json:rules.age16And17MinAnnual as=dollars}, what it returns of those made before the
  year of 16 not toward the {ref registered/resp.json:rules.age16And17MinCumulative as=dollars}, and one you made
  withdraws your excess; none reduces the contributions made, which the lifetime limit counts.
- `RespCalculator.RespRequest.OtherRefundOfPayments.date`: the day it was withdrawn, in the year.
- `RespCalculator.RespRequest.OtherRefundOfPayments.amount`: the contributions withdrawn.
- `RespCalculator.RespRequest.OtherRefundOfPayments.contributionsOfTheYear`: how much of it returns this year's own
  contributions. Left out, none.
- `RespCalculator.RespRequest.OtherRefundOfPayments.contributionsBeforeYearOf16`: how much of it returns contributions
  made before the year of 16. Left out, none.
- `RespCalculator.RespRequest.OtherRefundOfPayments.bySubscriber`: you withdrew it, from another plan of yours, so it
  withdraws your excess as far as there is one; otherwise another subscriber did.
- `RespCalculator.RespRequest.Withdrawal.date`: the date of the withdrawal, in the year. A grant is paid after its
  contribution's day, so a withdrawal on the day of a contribution reads the plan without that day's grants: the
  contribution isn't yet assisted, and its grant isn't in the grant account.
- `RespCalculator.RespRequest.Withdrawal.amount`: the withdrawal amount.
- `RespCalculator.RespRequest.Withdrawal.type`: EAP (box 042), PSE refund, non-educational refund, excess withdrawal, or
  AIP (box 040). An AIP is paid only after the 9th year following the year the plan opened to a subscriber whose
  beneficiaries are 21 and not eligible for an EAP, or in the plan's last year; any other is refused.
- `RespCalculator.RespRequest.Withdrawal.contributionsOfTheYear`: a refund of contributions': how much of it returns
  this year's own contributions, which then don't count toward the year's
  {ref registered/resp.json:rules.age16And17MinAnnual as=dollars}. On the day of a contribution it also says whether the
  refund takes it: the day's own contributions are taken last, after the grant-assisted ones and the year's earlier
  ones, and the part taken earns no grant. Left out, none.
- `RespCalculator.RespRequest.Withdrawal.contributionsBeforeYearOf16`: a refund of contributions': how much of it
  returns contributions made before the year of 16, which then don't count toward the
  {ref registered/resp.json:rules.age16And17MinCumulative as=dollars}. Left out, none.
- `RespCalculator.RespRequest.Withdrawal.propertyFairMarketValue`: an accumulated income payment's: what the plan's
  property was worth just before it. The payment makes the grant and Canada Learning Bond accounts repayable, but no
  more than this value's share for them (with the provincial amounts beside them). Left out, the property is taken to be
  worth at least the balances given, and both accounts are repaid in full.
- `RespCalculator.RespRequest.Withdrawal.program`: an EAP's: the program the beneficiary is enrolled in when it's paid,
  QUALIFYING (full-time) or SPECIFIED (part-time, 16 or older), from the school's enrolment confirmation. A plan pays a
  full-time student at most {ref registered/resp.json:rules.eapLimits[1].twelveMonthLimit as=dollars} in the 12 months
  ending at a payment until they have been enrolled 13 consecutive weeks in them, and a part-time student at most
  {ref registered/resp.json:rules.eapLimits[1].thirteenWeekLimit as=dollars} in the 13 weeks ending at it (ITA s.
  146.1(2)(g.1)); for a payment before March 28, 2023,
  {ref registered/resp.json:rules.eapLimits[0].twelveMonthLimit as=dollars} and
  {ref registered/resp.json:rules.eapLimits[0].thirteenWeekLimit as=dollars}. A payment past its day's limit is refused,
  and a refused withdrawal counts for nothing in the withdrawals after it. Withdrawals on the same day are taken in the
  order you list them: a payment counts the day's earlier ones the plan made, so of two that together pass the limit the
  first is paid where it is within the limit alone, and the second refused.
- `RespCalculator.RespRequest.Withdrawal.enrolledThirteenConsecutiveWeeks`: an EAP's to a full-time student: they have
  been enrolled throughout 13 consecutive weeks in the 12 months ending at the payment, so the 12 months' limit doesn't
  apply.
- `RespCalculator.RespRequest.otherEaps`: EAPs paid to or for the beneficiary outside this year's withdrawals (this
  plan's last year, the same promoter's other plans), dated, which count toward those limits.
- `RespCalculator.RespRequest.OtherEap.date`: the day the other EAP was paid.
- `RespCalculator.RespRequest.OtherEap.amount`: the other EAP's amount.
- `RespCalculator.RespRequest.approvedEapLimit`: a greater limit ESDC approved in writing for the beneficiary, in place
  of either.
