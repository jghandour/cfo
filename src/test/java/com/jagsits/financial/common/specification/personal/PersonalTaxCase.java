package com.jagsits.financial.common.specification.personal;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;
import java.util.Map;
import java.util.Set;
import lombok.Builder;
import org.jspecify.annotations.Nullable;

/**
 * One person's year, resident in Ontario all of it: the amounts as the slips and receipts give them, to the cent.
 *
 * @param employmentExpenses the expenses deducted under s. 8(1) in computing the employment income (T1 line 22900),
 *     past it a loss from the source (s. 5(2)): none under s. 8(1)(b), (m) to (o.2) or 8(1)(i)'s dues, which have
 *     lines of their own
 * @param unionDues the annual union, professional or like dues deducted under s. 8(1)(i) in computing the employment
 *     income (T1 line 21200), past it, with line 22900's expenses, a loss from the source (s. 5(2))
 * @param commissionEmployeeExpenses of them, those deducted as a commission employee under s. 8(1)(f) (T691 line 70)
 * @param baseCppContributions the employee's contributions payable under CPP s. 8(1), below the year's maximum
 * @param eiPremiums the employee's premiums payable under EI Act s. 67, below the year's maximum
 * @param pensionIncome a life annuity out of a registered pension plan: qualified pension income (s. 118(7)) at any
 *     age
 * @param enhancedCppContributions the employee's contributions payable under CPP s. 8(1.1) and (1.2), below the year's
 *     maximum
 * @param capitalGains the year's capital gains less capital losses (Schedule 3, line 19700), negative for a net loss
 * @param capitalLossesTransferred the capital losses of the graduated rate estate the legal representative elects to
 *     transfer to the last taxation year (s. 164(6)(c); T3 Schedule 1 line 1646), in full, before the inclusion rate:
 *     the year's capital losses (Schedule 3), none of them deducted in a preceding year (s. 164(6)(f))
 * @param terminalLossTransferred the part of the graduated rate estate's terminal loss (s. 20(16), s. 164(6)(b)) the
 *     legal representative elects to be deductible in computing the income of the last taxation year (s. 164(6)(d)),
 *     none of it deducted in a preceding year (s. 164(6)(f)), of a class whose business or property has no income on
 *     the return
 * @param rentalTerminalLossTransferred the part of that terminal loss elected on a class of the rental property whose
 *     rents rentalIncome holds: deducted in computing the income from that property (s. 20(1), (16)), line 12600 less it
 *     (PersonalTaxModel.rentalIncome); rentalIncome is the line as first filed
 * @param giftedSecuritiesCapitalGains capital gains on gifts of publicly listed securities (s. 38(a.1): nil for
 *     regular tax; s. 127.52(1)(d.1): 3/10 for minimum tax)
 * @param oasPension the OAS pension paid in the year (T4A(OAS) box 18), none of it repaid under s. 60(n)
 * @param otherIncome an amount on line 13000 included under s. 56(1) that no credit reads (a scholarship's taxable part, say)
 * @param rentalIncome the year's net rental income (line 12600), negative for a loss from the property
 * @param nonCapitalLosses the non-capital losses of other years not yet deducted (s. 111(1)(a), (3)(a)), one balance
 *     a loss year, keyed by it: a year past the year a loss carried back to it
 * @param netCapitalLosses the net capital losses of other years not yet applied (s. 111(1)(b), (3)(a)(i.1)), one
 *     balance a loss year, keyed by it, each at its loss year's inclusion rate (T4037 ch. 5, "Keep separate balances")
 * @param netCapitalLossesClaim what line 25300 claims (s. 111(1)(b), "such portion as the taxpayer may claim"), at
 *     the year's rate (the balances' A × B/C of s. 111(1.1)(a)); past what the balances give, refused; none, the most
 *     the year can use (sent empty, the engine choosing)
 * @param pre1986CapitalLossBalance the pre-1986 capital loss balance for the year (s. 111(8)), as the taxpayer's records
 *     give it (T4037 ch. 5: the net capital losses before May 23, 1985 not yet applied, less the capital gains
 *     deductions since); past the balances of loss years before 1986, refused
 * @param netCapitalLossForYearClaimed in the year of death and the year before (s. 111(2)), of the year's own net
 *     capital loss (Schedule 3 line 19900) what line 25300 deducts against any income (s. 111(1)(b) as s. 111(2)(a)
 *     reads it), after every balance of an earlier year (s. 111(3)(b)(ii)); none, the year's room (the engine's
 *     convention with no preceding year filed: docs/testing.md, Reference models: conventions, not law)
 * @param nonCapitalLossesClaim of the non-capital losses, what line 25200 claims (s. 111(1)(a)), deducted whole; past
 *     them, refused; none, the most the year can use (sent empty, the engine choosing)
 * @param minimumTaxCarryovers the additional taxes (s. 120.2(3)) of earlier years not yet deducted (T691 Part 8 line
 *     1), by the year each arose: a year seven before this one's left expires at its end (s. 120.2(1)(a)'s seven years)
 * @param minimumTaxCarryoverClaim of the carryover, what line 40427 claims (s. 120.2(1), "such amount as the
 *     individual claims"); past it, refused; none, all of it (sent so to the engine)
 * @param rrspDeduction the premiums the person claims under s. 146(5), within the limit
 * @param splitPensionReceived the pension the spouse elected to split to the person (s. 60.03(2), line 11600)
 * @param splitPensionDeducted the pension the person split to the spouse (s. 60(c), line 21000)
 * @param transferFromSpouse the spouse's unused amounts (s. 118.8, Schedule 2, line 32600), as amounts
 * @param ontarioTransferFromSpouse Ontario's (Taxation Act, 2007 s. 9(17), ON428 line 58640), as amounts
 * @param disability whether the person has a severe and prolonged impairment, certified (s. 118.3(1)(a) to (b)); under
 *     18, C(a)'s supplement too
 * @param spouseDisabilityTransferred whether the spouse transfers some of their s. 9(12) credit to the person (s.
 *     9(17)), as their return gives it
 * @param childAge the age of the one child, under 18, the person (alone) lives with and wholly supports in their home
 *     (s. 118(1)(b)(i), (ii)); none without
 * @param childNetIncome that child's net income
 * @param childInfirm whether the child is infirm as s. 118(1)(b.1) describes, likely dependent on others for long
 * @param childRelationship who the one child is to the person, with no second child (s. 251(6), s. 252(1)); none,
 *     their own child
 * @param secondChildAge a second such child's age, alone and with a first; none without
 * @param secondChildNetIncome that child's net income
 * @param secondChildInfirm whether that child is infirm as s. 118(1)(b.1) describes
 * @param adultDependantIncome the income of an infirm parent, 18 or older, dependent on the person (s. 118(1)(d)(i),
 *     (ii)(B)), for whom the person claims; none without
 * @param spouseInfirm whether the spouse is dependent on the person by reason of infirmity (s. 118(1)(a)'s C(A),
 *     (d)(i))
 * @param adultDependantDisabled whether that parent is entitled to s. 118.3(1), their income interest alone
 * @param householdAdultDependants how many infirm adults the spouse has a s. 9(6.1) or (13) credit for (s. 20(7)(a):
 *     "the individual or the individual's cohabiting spouse")
 * @param secondAdultDependantIncome the income of a second infirm parent, as the first's; none without
 * @param secondAdultDependantDisabled whether that parent is entitled to s. 118.3(1)
 * @param donations the person's total charitable gifts for the year (s. 118.1(1)), all claimed that the limit allows,
 *     none carried in
 * @param giftsClaim the gifts the return claims (Schedule 9 line 34000, s. 118.1(3) "such amount as the individual
 *     claims"), of the household's gifts (a couple's on either's {@code donations}, s. 118.1(1) "total charitable
 *     gifts" (c)(i)(A)): past them, or with the other's claim past them, refused; past line 9's limit, taken to it;
 *     none, the model's rule (the credit bringing the federal tax to nil)
 * @param foreignIncome the part of the interest from property in one other country (T5 box 15), before its tax
 * @param foreignTaxPaid the tax that country levied on it (T5 box 16), all of it paid
 * @param foreignTaxDeducted the non-business-income tax deducted under s. 20(12) (part of line 23200), the person's
 *     claim as drawn; past s. 126(7)'s non-business-income tax (the tax paid less s. 20(11)'s part), refused
 * @param foreignTaxCreditClaimed the federal foreign tax credit claimed (s. 126(1)(a), "such part ... as the taxpayer
 *     may claim"), line 40500 the least of it and what s. 126(1) allows (T2209 line 3); past T2209 line 1 (the
 *     non-business-income tax less the s. 20(12) deduction), refused; none, in full
 * @param splitEligibleDividends the eligible dividends that are split income (s. 120.4(1)), as TOSI's own calculator
 *     finds them
 * @param splitNonEligibleDividends the other dividends that are split income
 * @param splitOtherIncome the other income that is split income (s. 120.4(1) "split income" (c): a trust's income paid
 *     out of a private corporation's dividends, not designated), beside otherIncome, not in it
 * @param spouseSplitIncome the spouse's split income, deducted in computing their income (s. 20(1)(ww))
 * @param spouseCareAdjustedIncome the spouse's adjusted income for Ontario's CARE credit (Taxation Act, 2007 s.
 *     103.0.2(1)), a supporting person of the child (ITA s. 63(3)); none alone
 * @param finalReturn whether the person died in the year, this their final return (s. 70(1)); the deemed
 *     dispositions at death (s. 70(5)) in the gains
 * @param employmentOwedAtDeath on a final return, salary owed at death for a pay period ended before it (rights or
 *     things, s. 70(2)), apart from the employment income
 * @param dateOfDeath the day the person died in the year, on a final return
 * @param inflation the plan's inflation, each projected year's indexing factor but those {@code inflationByYear} gives
 * @param inflationByYear the projected years with a rate of their own (a request's {@code prices.rates}), each its
 *     growth over the year before
 * @param noSpouseAtYearEnd one of the couple died in the year: married at a time in it, but no cohabiting spouse on
 *     December 31 (Taxation Act, 2007 s. 20(2), (7))
 * @param deathOnLastDay with {@code noSpouseAtYearEnd}, the death on December 31: the child resided with both parents
 *     throughout the taxation year, the calendar year (s. 249(1)(c)), so s. 118(1)(b.1)(i) holds for either
 * @param spouseDiedEarlier on a final return, the spouse died earlier in the year: the person was the survivor,
 *     unmarried from that death to their own (s. 118(1)(b), (b.1)(ii); Taxation Act, 2007 s. 20(6)(b)(i))
 * @param spouseDiedSameDay on a final return, the spouse died the same day: no one survives to be the child's
 *     eligible individual at the end of the year (Taxation Act, 2007 s. 20(6)(b))
 * @param spouseMayClaimChildAsEligibleDependant the spouse, surviving the person, is entitled to the amount for an
 *     eligible dependant (s. 118(1)(b); Taxation Act, 2007 s. 9(4)) for the child, so no one may deduct the caregiver
 *     amount for them (s. 118(4)(c)), at 18 either (Taxation Act, 2007 s. 20(7)(b))
 * @param spouseMayClaimSecondChildAsEligibleDependant the same for the second child
 * @param childEligibleIndividual with {@code spouseDiedSameDay}, whether the person was the child's eligible
 *     individual (ITA s. 122.6) immediately before the child ceased to be their qualified dependant, at the deaths
 *     (Taxation Act, 2007 s. 20(6)(b)(i)), as the request names it; none, not named
 * @param supportsSpouse whether the person supports the spouse (s. 118(1)(a), Taxation Act, 2007 s. 9(3))
 * @param claimsSpouseAmount whether the return claims the spouse amount (T1 line 30300, s. 118(1)(a) "may be
 *     deducted"), as drawn: false leaves Ontario's s. 9(3) to the entitlement; with no spouse in the year, refused;
 *     none, the household's rule
 * @param spouseNetIncome the spouse's net income (line 23600), with whom the person lived all year; none alone
 * @param adoptionExpenses the eligible adoption expenses (s. 118.01(1)) for the one eligible child whose adoption
 *     period ended in the year, the person claiming the whole credit (s. 118.01(2) C)
 * @param adoptionReimbursements the reimbursements and other assistance anyone was entitled to for them (D)
 * @param homeBuyersAmount for a qualifying home acquired in the year (s. 118.05(1)), the part of s. 118.05(3)'s
 *     $10,000 the person claims, another entitled for the home claiming the rest (s. 118.05(4))
 * @param tuitionFees the fees for the person's tuition paid in respect of the year that s. 118.5(1)(a) allows
 * @param tuitionCarriedForward the unused tuition credits at the end of the year before (s. 118.61(1)), as the amount
 *     whose credit at this year's appropriate percentage they are (s. 118.61(4))
 * @param ontarioTuitionCarriedForward the unused Ontario tuition and education credits at the end of the year before
 *     (Taxation Act, 2007 s. 9(14)(b)), as the amount whose credit at the lowest rate they are
 * @param tuitionDesignated the amount the person designates for the purpose of s. 118.8 or 118.9 (s. 118.81(b)), as
 *     the amount whose credit it is
 * @param tuitionFromChild the amount a child designates to the person for s. 118.9, the only one designated
 * @param childCareExpenses child care expenses (s. 63(3)) the person paid for services in the year for their own
 *     children, so they could work, receipted, none reimbursed (s. 63(1)(c), (d)); no supporting person (s. 63(3):
 *     alone, no other parent living with them)
 * @param medicalExpenses the medical expenses (s. 118.2(2)) paid for the person, their spouse and their children under 18
 *     (s. 118.2(1) B), receipted, none reimbursed
 * @param electsRightsOrThings whether the salary owed at death goes on the separate return (s. 70(2)), as a couple's
 *     household decides it (CoupleCase); none, the person's own least tax decides
 * @param rightsOrThingsInEmployment of the employment income, the salary owed at death the final return includes (s.
 *     70(2)): the value of a right or thing, not remuneration the person received (s. 63(3) "earned income" (a))
 * @param childsEligibleIndividualElsewhere the one child's eligible individual (ITA s. 122.6) is another who supports
 *     them in a home of their own, the one the request names: not the person, so no B for them (Taxation Act, 2007 s.
 *     20(6)(b))
 * @param adultDependantAgeAtYearEnd the infirm adult's age at the end of the year, for their own tax s. 118.3(2)(d) reads;
 *     none, 80
 * @param adultCaregiverElsewhere the infirm adult's s. 118(1)(d) amount another's, the portion s. 118(4)(d) leaves
 *     this return nil, or barred (s. 118(4)(c))
 * @param ontarioAdultCaregiverElsewhere their Taxation Act, 2007 s. 9(6.1) amount the same (s. 8 para. 6), and with it
 *     their C in s. 20(3) another's (s. 20(7))
 * @param adultDisabilityElsewhere their s. 118.3(2) amount another's (s. 118.3(3)), or this return not entitled to it
 * @param ontarioAdultDisabilityElsewhere their s. 9(13) amount the same
 * @param adultInC whether the person includes the infirm adult in C of s. 20(3) (s. 20(7), (8)); none, as their s.
 *     9(6.1) entitlement
 * @param nonCapitalLossCarriedBack T1A lines 66270, 66260 and 66250: the year's non-capital loss the person asks to
 *     carry to the first, second and third previous year (s. 111(1)(a)); empty, none
 * @param netCapitalLossCarriedBack T1A lines 66380, 66370 and 66360: the year's net capital loss, the allowable part,
 *     to the same years (s. 111(1)(b)); empty, none
 * @param rrifPayments a RRIF's or LIF's taxable payments (T4RIF box 16, s. 146.3(5); a LIF a locked-in RRIF, taxed as
 *     one: T4040 Chart 5): pension income under s. 118(7) only at age 65+ (line 11500 then, line 13000 before),
 *     eligible for the pension credit (s. 118(3)) and a split (s. 60.03(1) "eligible pension income") then
 * @param splitNonEligiblePensionReceived of {@code splitPensionReceived}, the part that does not qualify as eligible
 *     pension income of a transferee under 65 under Form T1032 Note 1 / s. 60.03(2)(b)
 * @param carryingCharges carrying charges and interest expenses deducted on line 22100 (s. 20(1)(c), (bb))
 * @param shareholderLoanRepaid repayment of a s. 15(2) shareholder loan deducted under s. 20(1)(j) (part of line 23200)
 * @param rrspIncome RRSP income included on line 12900 (s. 146(8))
 * @param netFederalSupplements GIS and Allowance benefits included on line 14600 (s. 56(1)(a.1)) and deducted at line
 *     25000 (s. 110(1)(f)(ii)) net of Part I.2 recovery above OAS (s. 248(28)(a))
 * @param usSocialSecurityBenefits benefits under the United States' social security legislation (Canada–U.S. Tax
 *     Convention Art. XVIII(5)(a)): taxable as though a CPP benefit, so on line 11500 but not pension income (s.
 *     118(8)(b)); 15% exempt (deducted under s. 110(1)(f)(i))
 * @param usSocialSecurityBenefitsSinceBefore1996 meets s. 110(1)(h)(i) or (ii): a fact the request states
 * @param usSocialSecurityStateTaxPaid income tax a U.S. state levied on the benefits, all of it paid (the convention
 *     covers only the U.S. federal tax)
 * @param usSocialSecurityBenefitsStateTaxed the portion of the benefits that tax was imposed on (s. 126(6)(c))
 * @param cppDisabilityBenefits CPP disability benefits included in {@code cppBenefits} (line 11410; in s. 63(3) earned
 *     income)
 * @param diesNextYear dies in the following year: gifts limit in the year is 100% of net income (s. 118.1(1)(a)(ii)),
 *     and carried-in net capital losses follow s. 111(2)(a)
 * @param donationsCarriedForward household charitable gifts from the five preceding years by donation year (s. 118.1(1))
 * @param ownGifts gifts made when not the other's spouse in the year, claimed on this return only (s. 118.1(1)(c))
 * @param ownGiftsCarriedForward earlier years' own gifts by donation year, claimed oldest first before that year's pool
 * @param weeksSupportingPersonUnavailable weeks under s. 63(2) C(i) when the other supporting person was unavailable
 * @param childCareElectedHigherIncomeFirst where supporting persons have equal income (s. 63(2.1)), true if the first
 *     person is elected as the higher-income spouse, false if the second, null if no election
 * @param monthsMarried months of marriage/common-law partnership in the year for pension splitting (s. 60.03(1) B)
 * @param unionDate date the couple's union began in the year; after Jan 1, both were unmarried before it (s. 118(1)(b))
 * @param separatedInYear spouses separated during the year and lived separate and apart at year end: (a) reads
 *     married-period income (C.1), (b) and (b.1)(ii) reach the post-separation home, (b.1)(i) and Dec 31 spouse rules fail
 * @param separationIncome income during the married non-separated period in a separation year (s. 118(1)(a) C.1)
 * @param spouseChildCareDeduction the spouse's s. 63 child care deduction when both spouses deduct for one disabled
 *     child (s. 118.3(1) C(a)(ii)(A))
 * @param settledWorkersBenefitAddBack s. 120.4(3)'s B on a couple's return, the couple's (CoupleCase); null: one
 *     alone's own
 * @param childDisabled whether the first child under 18 is entitled to the disability tax credit (s. 118.3(1))
 * @param secondChildDisabled whether the second child under 18 is entitled to the disability tax credit (s. 118.3(1))
 * @param basicAdvancedWorkersBenefit ACWB basic payments received in respect of the year (RC210 box 10, Schedule 6
 *     line 38120; s. 122.72(1) read without s. 122.7(3))
 * @param advancedWorkersBenefitDisabilitySupplement ACWB disability supplement payments received in respect of the
 *     year (RC210 box 11, Schedule 6 line 38122; s. 122.72(1) read without s. 122.7(2))
 * @param incomeTaxDeducted income tax deducted at source (T1 line 43700)
 * @param cppOverpayment CPP overpayment (T1 line 44800)
 * @param eiOverpayment EI overpayment (T1 line 45000)
 * @param instalmentsPaid instalments paid for the year (T1 line 47600)
 * @param instalmentBasesLastYear preceding year's instalment bases, one a tax (s. 156(3), Reg. 5300; s. 180.2(6); s.
 *     204.94(4); Taxation Act, 2007 s. 115(3))
 * @param instalmentBasesYearBefore second preceding year's
 * @param netTaxOwingLastYear preceding year's net tax owing (s. 156.1(1)): the taxes less the tax deducted and the
 *     refundable credits deemed paid by the balance-due day (s. 156.1(1.1)(b)), negative where they pass the taxes
 * @param netTaxOwingYearBefore second preceding year's net tax owing (s. 156.1(1))
 * @param t5Slips T5 slips (Statement of Investment Income), added alongside direct amounts when present
 * @param t3Slips T3 slips (Statement of Trust Income Allocations and Designations), added alongside direct amounts
 * @param capitalGainsInclusion a stress case's inclusion rate in force for the year in place of the law's half
 *     (s. 38(a), (b); the request's {@code lawChanges}, a single rate with no lower tier); none, the law's
 * @param inclusionChange that stress case's rate and the year it starts, for the rate of each loss year's balance
 *     (s. 111(1.1)(a)'s C); none, every loss year's the law's half
 * @param splitPensionDeductionLastYear the preceding year's T1 line 21000 (the request's
 *     {@code splitPensionDeductionLastYear}): no figure of this year's return reads it, each year's T1032 its own
 *     joint election (s. 60.03(1) "pensioner", "split-pension amount": "for the year"), so it moves nothing where the
 *     year's election is given; only the calculator's LEAST_TAX search, which the model doesn't make, weighs it
 * @param payDeductionsWorked the request leaves out what was deducted from pay ({@code payDeductions}): the
 *     contributions and the premium are PayDeductionsModel's on the pay, as one employer's
 * @param eiExempt the employment isn't insurable (the request's {@code eiExempt}): no premium where it is worked
 * @param birthDate the day of birth, given in the request where present, in the year less the age
 * @param ageLeftOut the request gives the birth date alone, its age the year less the birth year
 * @param pensionableEarnings in a year CPP covers in part, the pay received in the months it covers (T4 box 26)
 * @param pensionableMonths in such a year, the months it covers as the request gives them (T4127's PM); none, from
 *     the birth date
 * @param disabledMonths where the pay deductions are worked, the months of the year excluded from the contributory
 *     period by reason of disability (the request's {@code disabledMonths}, CPP Act s. 12(1)(b))
 * @param cppElectedToStop where the pay deductions are worked, the month an election to stop contributing was made in
 *     (form CPT30, the request's {@code cppElectedToStop}, s. 12(1)(c)(ii)), a retirement pension being payable; none,
 *     no election in effect
 * @param cppElectionRevoked the month that election, made in an earlier year, was revoked in (CPT30 Part D, the
 *     request's {@code cppElectionRevoked}, s. 12(1.1)(c)); none, not revoked
 * @param cppRetirementPensionFirstPayment the month a retirement pension is first paid for (the request's
 *     {@code cppRetirementPensionFirstPayment}, s. 19(d)); none, none becomes payable in the year
 * @param disabilitySupportsDeduction disability supports deduction claimed on T1 line 21500 (s. 64)
 * @param movingExpenses moving expenses claimed on T1 line 21900 for an eligible relocation (s. 62(1))
 * @param giftsMadeByThem on a final return, of the household's {@code donations}, the gifts the person made in the
 *     year (s. 118.1(1) "total charitable gifts" (c)(i)(B)): with their {@code ownGifts}, what the year before may claim
 * @param giftsClaimedInYearBefore on a final return, the year before's Schedule 9 line 34000 as reassessed for the
 *     year's gifts (s. 118.1(3), s. 152(6)(c)), its earlier years' gifts first (s. 118.1(2.1)); none, nothing carried
 *     back (the model chooses nothing: drawn and given to both sides)
 * @param estateGifts the graduated rate estate's gifts this return may claim (s. 118.1(1) "total charitable gifts"
 *     (c)(i)(C), with (5.1)): a final return's or the year before's alone, the person's, never the spouse's pool
 * @param fullTimeStudentOver13Weeks enrolled as a full-time student at a designated educational institution for more than
 *     13 weeks in the year (s. 122.7(1) "ineligible individual" (b))
 * @param businesses the person's businesses carried on alone in the year, one Form T2125 each, its fiscal period the
 *     calendar year (s. 249.1(1)(b)(i)) or the part of it to the death (T2125Model)
 * @param selfEmployedContributionsLastYear the contributions required on the preceding year's self-employed earnings
 *     (CPP Act s. 33(3)(a)(ii), (b)(ii)(A))
 * @param selfEmployedContributionsYearBefore the second preceding year's (s. 33(3)(b))
 */
@Builder(toBuilder = true)
public record PersonalTaxCase(
        int year,
        int age,
        BigDecimal employmentIncome,
        BigDecimal employmentExpenses,
        BigDecimal unionDues,
        BigDecimal commissionEmployeeExpenses,
        BigDecimal baseCppContributions,
        BigDecimal enhancedCppContributions,
        BigDecimal eiPremiums,
        BigDecimal pensionIncome,
        BigDecimal oasPension,
        BigDecimal cppBenefits,
        BigDecimal otherIncome,
        BigDecimal rentalIncome,
        Map<Integer, BigDecimal> nonCapitalLosses,
        Map<Integer, BigDecimal> netCapitalLosses,
        @Nullable BigDecimal netCapitalLossesClaim,
        BigDecimal pre1986CapitalLossBalance,
        @Nullable BigDecimal netCapitalLossForYearClaimed,
        @Nullable BigDecimal nonCapitalLossesClaim,
        Map<Integer, BigDecimal> minimumTaxCarryovers,
        @Nullable BigDecimal minimumTaxCarryoverClaim,
        BigDecimal interest,
        BigDecimal eligibleDividends,
        BigDecimal nonEligibleDividends,
        BigDecimal capitalGains,
        BigDecimal capitalLossesTransferred,
        BigDecimal terminalLossTransferred,
        BigDecimal rentalTerminalLossTransferred,
        BigDecimal rrspDeduction,
        BigDecimal splitPensionReceived,
        BigDecimal splitPensionDeducted,
        @Nullable BigDecimal spouseNetIncome,
        BigDecimal transferFromSpouse,
        BigDecimal ontarioTransferFromSpouse,
        boolean supportsSpouse,
        @Nullable Boolean claimsSpouseAmount,
        boolean disability,
        boolean spouseDisabilityTransferred,
        @Nullable Integer childAge,
        BigDecimal childNetIncome,
        boolean childInfirm,
        @Nullable Relationship childRelationship,
        @Nullable Integer secondChildAge,
        BigDecimal secondChildNetIncome,
        boolean secondChildInfirm,
        @Nullable BigDecimal adultDependantIncome,
        boolean spouseInfirm,
        boolean adultDependantDisabled,
        int householdAdultDependants,
        @Nullable BigDecimal secondAdultDependantIncome,
        boolean secondAdultDependantDisabled,
        BigDecimal donations,
        @Nullable BigDecimal giftsClaim,
        BigDecimal foreignIncome,
        BigDecimal foreignTaxPaid,
        BigDecimal foreignTaxDeducted,
        @Nullable BigDecimal foreignTaxCreditClaimed,
        BigDecimal splitEligibleDividends,
        BigDecimal splitNonEligibleDividends,
        BigDecimal splitOtherIncome,
        BigDecimal spouseSplitIncome,
        @Nullable BigDecimal spouseCareAdjustedIncome,
        boolean finalReturn,
        BigDecimal employmentOwedAtDeath,
        @Nullable LocalDate dateOfDeath,
        BigDecimal inflation,
        Map<Integer, BigDecimal> inflationByYear,
        boolean noSpouseAtYearEnd,
        boolean deathOnLastDay,
        boolean spouseDiedEarlier,
        boolean spouseDiedSameDay,
        boolean spouseMayClaimChildAsEligibleDependant,
        boolean spouseMayClaimSecondChildAsEligibleDependant,
        @Nullable Boolean childEligibleIndividual,
        BigDecimal adoptionExpenses,
        BigDecimal adoptionReimbursements,
        BigDecimal homeBuyersAmount,
        BigDecimal tuitionFees,
        BigDecimal tuitionCarriedForward,
        BigDecimal ontarioTuitionCarriedForward,
        BigDecimal tuitionDesignated,
        BigDecimal tuitionFromChild,
        BigDecimal childCareExpenses,
        BigDecimal medicalExpenses,
        BigDecimal rightsOrThingsInEmployment,
        @Nullable Boolean electsRightsOrThings,
        boolean childsEligibleIndividualElsewhere,
        @Nullable Integer adultDependantAgeAtYearEnd,
        boolean adultCaregiverElsewhere,
        boolean ontarioAdultCaregiverElsewhere,
        boolean adultDisabilityElsewhere,
        boolean ontarioAdultDisabilityElsewhere,
        @Nullable Boolean adultInC,
        List<BigDecimal> nonCapitalLossCarriedBack,
        List<BigDecimal> netCapitalLossCarriedBack,
        BigDecimal rrifPayments,
        BigDecimal splitNonEligiblePensionReceived,
        BigDecimal carryingCharges,
        BigDecimal shareholderLoanRepaid,
        BigDecimal rrspIncome,
        BigDecimal netFederalSupplements,
        BigDecimal usSocialSecurityBenefits,
        boolean usSocialSecurityBenefitsSinceBefore1996,
        BigDecimal usSocialSecurityStateTaxPaid,
        BigDecimal usSocialSecurityBenefitsStateTaxed,
        BigDecimal cppDisabilityBenefits,
        boolean diesNextYear,
        Map<Integer, BigDecimal> donationsCarriedForward,
        BigDecimal ownGifts,
        Map<Integer, BigDecimal> ownGiftsCarriedForward,
        int weeksSupportingPersonUnavailable,
        @Nullable Boolean childCareElectedHigherIncomeFirst,
        int monthsMarried,
        @Nullable LocalDate unionDate,
        boolean separatedInYear,
        @Nullable SeparationIncome separationIncome,
        BigDecimal spouseChildCareDeduction,
        boolean childDisabled,
        boolean secondChildDisabled,
        BigDecimal basicAdvancedWorkersBenefit,
        BigDecimal advancedWorkersBenefitDisabilitySupplement,
        BigDecimal incomeTaxDeducted,
        BigDecimal cppOverpayment,
        BigDecimal eiOverpayment,
        BigDecimal instalmentsPaid,
        InstalmentBases instalmentBasesLastYear,
        InstalmentBases instalmentBasesYearBefore,
        BigDecimal netTaxOwingLastYear,
        BigDecimal netTaxOwingYearBefore,
        List<T5Slip> t5Slips,
        List<T3Slip> t3Slips,
        @Nullable Claimant taxpayer,
        @Nullable Relationship secondChildRelationship,
        @Nullable Relationship adultDependantRelationship,
        @Nullable Boolean adultDependantInfirm,
        @Nullable Integer secondAdultDependantAgeAtYearEnd,
        @Nullable Relationship secondAdultDependantRelationship,
        @Nullable Boolean secondAdultDependantInfirm,
        @Nullable Boolean claimsProvincialSpouseAmount,
        @Nullable DependantClaims firstChildClaims,
        @Nullable DependantClaims secondChildClaims,
        @Nullable DependantClaims firstAdultClaims,
        @Nullable DependantClaims secondAdultClaims,
        @Nullable SeparateReturnClaims finalReturnClaims,
        @Nullable SeparateReturnClaims rightsOrThingsClaims,
        @Nullable Boolean rightsOrThingsClaimsSpouseAmount,
        @Nullable Boolean rightsOrThingsClaimsProvincialSpouseAmount,
        @Nullable Boolean claimsDisabilityAmount,
        List<MedicalExpense> ownMedicalExpenses,
        List<MedicalExpense> spouseMedicalExpenses,
        List<MedicalExpense> firstChildMedicalExpenses,
        List<MedicalExpense> secondChildMedicalExpenses,
        List<MedicalExpense> firstAdultMedicalExpenses,
        List<MedicalExpense> secondAdultMedicalExpenses,
        List<ChildCarePayment> childCarePayments,
        List<ChildCarePayment> spouseChildCarePayments,
        @Nullable BigDecimal settledChildCareDeduction,
        BigDecimal spouseChildCareExpenses,
        boolean spouseDisabled,
        boolean spouseFinalReturn,
        boolean spouseMayClaimFirstAdultAsEligibleDependant,
        boolean spouseMayClaimSecondAdultAsEligibleDependant,
        boolean spouseClaimedChildAsEligibleDependant,
        boolean spouseClaimedSecondChildAsEligibleDependant,
        boolean adultEligibleDependantElsewhere,
        @Nullable BigDecimal capitalGainsInclusion,
        LossCarryBackModel.@Nullable InclusionChange inclusionChange,
        BigDecimal splitPensionDeductionLastYear,
        boolean payDeductionsWorked,
        boolean eiExempt,
        @Nullable LocalDate birthDate,
        boolean ageLeftOut,
        @Nullable BigDecimal pensionableEarnings,
        @Nullable Integer pensionableMonths,
        Set<Integer> disabledMonths,
        @Nullable YearMonth cppElectedToStop,
        @Nullable YearMonth cppElectionRevoked,
        @Nullable YearMonth cppRetirementPensionFirstPayment,
        BigDecimal disabilitySupportsDeduction,
        BigDecimal movingExpenses,
        boolean fullTimeStudentOver13Weeks,
        BigDecimal giftedSecuritiesCapitalGains,
        BigDecimal giftsMadeByThem,
        @Nullable BigDecimal giftsClaimedInYearBefore,
        BigDecimal estateGifts,
        @Nullable BigDecimal settledWorkersBenefitAddBack,
        List<T2125> businesses,
        BigDecimal selfEmployedContributionsLastYear,
        BigDecimal selfEmployedContributionsYearBefore,
        BigDecimal foreignCarryingCharges,
        BigDecimal fhsaOtherIncome,
        BigDecimal fhsaDeduction,
        @Nullable BigDecimal wageInflation,
        Map<Integer, BigDecimal> wageInflationByYear,
        List<T4Slip> t4Slips) {

    public static PersonalTaxCaseBuilder builder() {
        return new PersonalTaxCaseBuilder()
                .inflationByYear(Map.of())
                .t5Slips(List.of())
                .t3Slips(List.of())
                .ownMedicalExpenses(List.of())
                .spouseMedicalExpenses(List.of())
                .firstChildMedicalExpenses(List.of())
                .secondChildMedicalExpenses(List.of())
                .firstAdultMedicalExpenses(List.of())
                .secondAdultMedicalExpenses(List.of())
                .childCarePayments(List.of())
                .spouseChildCarePayments(List.of())
                .businesses(List.of())
                .wageInflationByYear(Map.of())
                .t4Slips(List.of());
    }

    /**
     * Compact constructor defaulting new fields to zero/empty when older {@code PersonalTaxCase.builder()} callers leave
     * them unset.
     */
    public PersonalTaxCase {
        unionDues = unionDues == null ? BigDecimal.ZERO : unionDues;
        rrifPayments = rrifPayments == null ? BigDecimal.ZERO : rrifPayments;
        capitalLossesTransferred = capitalLossesTransferred == null ? BigDecimal.ZERO : capitalLossesTransferred;
        terminalLossTransferred = terminalLossTransferred == null ? BigDecimal.ZERO : terminalLossTransferred;
        rentalTerminalLossTransferred =
                rentalTerminalLossTransferred == null ? BigDecimal.ZERO : rentalTerminalLossTransferred;
        pre1986CapitalLossBalance = pre1986CapitalLossBalance == null ? BigDecimal.ZERO : pre1986CapitalLossBalance;
        minimumTaxCarryovers = minimumTaxCarryovers == null
                ? Map.of()
                : java.util.Collections.unmodifiableSortedMap(new java.util.TreeMap<>(minimumTaxCarryovers));
        nonCapitalLosses = nonCapitalLosses == null
                ? Map.of()
                : java.util.Collections.unmodifiableSortedMap(new java.util.TreeMap<>(nonCapitalLosses));
        netCapitalLosses = netCapitalLosses == null
                ? Map.of()
                : java.util.Collections.unmodifiableSortedMap(new java.util.TreeMap<>(netCapitalLosses));
        splitNonEligiblePensionReceived =
                splitNonEligiblePensionReceived == null ? BigDecimal.ZERO : splitNonEligiblePensionReceived;
        carryingCharges = carryingCharges == null ? BigDecimal.ZERO : carryingCharges;
        foreignCarryingCharges = foreignCarryingCharges == null ? BigDecimal.ZERO : foreignCarryingCharges;
        shareholderLoanRepaid = shareholderLoanRepaid == null ? BigDecimal.ZERO : shareholderLoanRepaid;
        rrspIncome = rrspIncome == null ? BigDecimal.ZERO : rrspIncome;
        netFederalSupplements = netFederalSupplements == null ? BigDecimal.ZERO : netFederalSupplements;
        usSocialSecurityBenefits = usSocialSecurityBenefits == null ? BigDecimal.ZERO : usSocialSecurityBenefits;
        usSocialSecurityStateTaxPaid =
                usSocialSecurityStateTaxPaid == null ? BigDecimal.ZERO : usSocialSecurityStateTaxPaid;
        usSocialSecurityBenefitsStateTaxed =
                usSocialSecurityBenefitsStateTaxed == null ? BigDecimal.ZERO : usSocialSecurityBenefitsStateTaxed;
        cppDisabilityBenefits = cppDisabilityBenefits == null ? BigDecimal.ZERO : cppDisabilityBenefits;
        donationsCarriedForward = donationsCarriedForward == null ? Map.of() : donationsCarriedForward;
        ownGifts = ownGifts == null ? BigDecimal.ZERO : ownGifts;
        ownGiftsCarriedForward = ownGiftsCarriedForward == null ? Map.of() : ownGiftsCarriedForward;
        if (monthsMarried == 0) {
            monthsMarried = 12;
        }
        spouseChildCareDeduction = spouseChildCareDeduction == null ? BigDecimal.ZERO : spouseChildCareDeduction;
        basicAdvancedWorkersBenefit =
                basicAdvancedWorkersBenefit == null ? BigDecimal.ZERO : basicAdvancedWorkersBenefit;
        advancedWorkersBenefitDisabilitySupplement = advancedWorkersBenefitDisabilitySupplement == null
                ? BigDecimal.ZERO
                : advancedWorkersBenefitDisabilitySupplement;
        incomeTaxDeducted = incomeTaxDeducted == null ? BigDecimal.ZERO : incomeTaxDeducted;
        cppOverpayment = cppOverpayment == null ? BigDecimal.ZERO : cppOverpayment;
        eiOverpayment = eiOverpayment == null ? BigDecimal.ZERO : eiOverpayment;
        instalmentsPaid = instalmentsPaid == null ? BigDecimal.ZERO : instalmentsPaid;
        instalmentBasesLastYear = instalmentBasesLastYear == null ? InstalmentBases.NONE : instalmentBasesLastYear;
        instalmentBasesYearBefore =
                instalmentBasesYearBefore == null ? InstalmentBases.NONE : instalmentBasesYearBefore;
        netTaxOwingLastYear = netTaxOwingLastYear == null ? BigDecimal.ZERO : netTaxOwingLastYear;
        netTaxOwingYearBefore = netTaxOwingYearBefore == null ? BigDecimal.ZERO : netTaxOwingYearBefore;
        t5Slips = t5Slips == null ? List.of() : List.copyOf(t5Slips);
        t3Slips = t3Slips == null ? List.of() : List.copyOf(t3Slips);
        ownMedicalExpenses = ownMedicalExpenses == null ? List.of() : List.copyOf(ownMedicalExpenses);
        spouseMedicalExpenses = spouseMedicalExpenses == null ? List.of() : List.copyOf(spouseMedicalExpenses);
        firstChildMedicalExpenses =
                firstChildMedicalExpenses == null ? List.of() : List.copyOf(firstChildMedicalExpenses);
        secondChildMedicalExpenses =
                secondChildMedicalExpenses == null ? List.of() : List.copyOf(secondChildMedicalExpenses);
        firstAdultMedicalExpenses =
                firstAdultMedicalExpenses == null ? List.of() : List.copyOf(firstAdultMedicalExpenses);
        secondAdultMedicalExpenses =
                secondAdultMedicalExpenses == null ? List.of() : List.copyOf(secondAdultMedicalExpenses);
        childCarePayments = childCarePayments == null ? List.of() : List.copyOf(childCarePayments);
        spouseChildCarePayments = spouseChildCarePayments == null ? List.of() : List.copyOf(spouseChildCarePayments);
        spouseChildCareExpenses = spouseChildCareExpenses == null ? BigDecimal.ZERO : spouseChildCareExpenses;
        splitPensionDeductionLastYear =
                splitPensionDeductionLastYear == null ? BigDecimal.ZERO : splitPensionDeductionLastYear;
        disabledMonths = disabledMonths == null
                ? Set.of()
                : java.util.Collections.unmodifiableSortedSet(new java.util.TreeSet<>(disabledMonths));
        disabilitySupportsDeduction =
                disabilitySupportsDeduction == null ? BigDecimal.ZERO : disabilitySupportsDeduction;
        movingExpenses = movingExpenses == null ? BigDecimal.ZERO : movingExpenses;
        giftedSecuritiesCapitalGains =
                giftedSecuritiesCapitalGains == null ? BigDecimal.ZERO : giftedSecuritiesCapitalGains;
        giftsMadeByThem = giftsMadeByThem == null ? BigDecimal.ZERO : giftsMadeByThem;
        estateGifts = estateGifts == null ? BigDecimal.ZERO : estateGifts;
        businesses = businesses == null ? List.of() : List.copyOf(businesses);
        selfEmployedContributionsLastYear =
                selfEmployedContributionsLastYear == null ? BigDecimal.ZERO : selfEmployedContributionsLastYear;
        selfEmployedContributionsYearBefore =
                selfEmployedContributionsYearBefore == null ? BigDecimal.ZERO : selfEmployedContributionsYearBefore;
        fhsaOtherIncome = fhsaOtherIncome == null ? BigDecimal.ZERO : fhsaOtherIncome;
        fhsaDeduction = fhsaDeduction == null ? BigDecimal.ZERO : fhsaDeduction;
        wageInflationByYear = wageInflationByYear == null ? Map.of() : Map.copyOf(wageInflationByYear);
        t4Slips = t4Slips == null ? List.of() : List.copyOf(t4Slips);
    }

    /**
     * One employer's T4 slip boxes for Schedule 8 Part 3 and T2204: pensionable earnings (box 26), insurable earnings
     * (box 24), employee CPP (box 16), second additional CPP (box 16A), and EI premiums (box 18).
     */
    @Builder(toBuilder = true)
    public record T4Slip(
            BigDecimal pensionableEarnings,
            BigDecimal insurableEarnings,
            BigDecimal cpp,
            BigDecimal secondAdditionalCpp,
            BigDecimal eiPremiums) {

        public T4Slip {
            pensionableEarnings = pensionableEarnings == null ? BigDecimal.ZERO : pensionableEarnings;
            insurableEarnings = insurableEarnings == null ? BigDecimal.ZERO : insurableEarnings;
            cpp = cpp == null ? BigDecimal.ZERO : cpp;
            secondAdditionalCpp = secondAdditionalCpp == null ? BigDecimal.ZERO : secondAdditionalCpp;
            eiPremiums = eiPremiums == null ? BigDecimal.ZERO : eiPremiums;
        }
    }

    /**
     * One Form T2125 (Statement of Business or Professional Activities): a business, profession or commission
     * activity the person carries on alone, each field its line as the request names it (the business part of each
     * expense only, s. 18(1)(a), (h)); nothing of a partnership (Parts 5's 5A to 9943 and 8) or of the quick method's
     * own computation beyond its two amounts. The meals are the amounts paid, s. 67.1 deeming the deductible part
     * (line 8523); the work space in the home is Part 7's, its s. 18(12)(a) condition met (the request asserts it).
     */
    @Builder(toBuilder = true)
    public record T2125(
            Type type,
            BigDecimal grossSales,
            BigDecimal salesTaxAndAdjustments,
            BigDecimal quickMethodTaxCollected,
            BigDecimal quickMethodTaxRemitted,
            BigDecimal reservesDeductedLastYear,
            BigDecimal otherIncome,
            BigDecimal openingInventory,
            BigDecimal purchases,
            BigDecimal directWageCosts,
            BigDecimal subcontracts,
            BigDecimal otherCosts,
            BigDecimal closingInventory,
            BigDecimal advertising,
            BigDecimal mealsAndEntertainment,
            BigDecimal longHaulTruckDriverMeals,
            BigDecimal badDebts,
            BigDecimal insurance,
            BigDecimal interestAndBankCharges,
            BigDecimal businessTaxesLicencesAndMemberships,
            BigDecimal officeExpenses,
            BigDecimal officeStationeryAndSupplies,
            BigDecimal professionalFees,
            BigDecimal managementAndAdministrationFees,
            BigDecimal rent,
            BigDecimal repairsAndMaintenance,
            BigDecimal salariesWagesAndBenefits,
            BigDecimal propertyTaxes,
            BigDecimal travelExpenses,
            BigDecimal utilities,
            BigDecimal fuelCosts,
            BigDecimal deliveryFreightAndExpress,
            BigDecimal motorVehicleExpenses,
            BigDecimal capitalCostAllowance,
            BigDecimal otherExpenses,
            BigDecimal workSpaceInHomeExpenses,
            BigDecimal workSpaceInHomeCapitalCostAllowance,
            BigDecimal workSpaceInHomeCarriedForward) {

        /** Which part of the form and which T1 lines: 3A and 13499/13500, 3B and 13699/13700, 3A and 13899/13900. */
        public enum Type {
            BUSINESS,
            PROFESSIONAL,
            COMMISSION
        }

        /** A business of {@code type} with nothing on any line. */
        public static T2125Builder of(Type type) {
            BigDecimal nil = BigDecimal.ZERO;
            return builder()
                    .type(type)
                    .grossSales(nil)
                    .salesTaxAndAdjustments(nil)
                    .quickMethodTaxCollected(nil)
                    .quickMethodTaxRemitted(nil)
                    .reservesDeductedLastYear(nil)
                    .otherIncome(nil)
                    .openingInventory(nil)
                    .purchases(nil)
                    .directWageCosts(nil)
                    .subcontracts(nil)
                    .otherCosts(nil)
                    .closingInventory(nil)
                    .advertising(nil)
                    .mealsAndEntertainment(nil)
                    .longHaulTruckDriverMeals(nil)
                    .badDebts(nil)
                    .insurance(nil)
                    .interestAndBankCharges(nil)
                    .businessTaxesLicencesAndMemberships(nil)
                    .officeExpenses(nil)
                    .officeStationeryAndSupplies(nil)
                    .professionalFees(nil)
                    .managementAndAdministrationFees(nil)
                    .rent(nil)
                    .repairsAndMaintenance(nil)
                    .salariesWagesAndBenefits(nil)
                    .propertyTaxes(nil)
                    .travelExpenses(nil)
                    .utilities(nil)
                    .fuelCosts(nil)
                    .deliveryFreightAndExpress(nil)
                    .motorVehicleExpenses(nil)
                    .capitalCostAllowance(nil)
                    .otherExpenses(nil)
                    .workSpaceInHomeExpenses(nil)
                    .workSpaceInHomeCapitalCostAllowance(nil)
                    .workSpaceInHomeCarriedForward(nil);
        }
    }

    /**
     * One T5 slip (Statement of Investment Income): interest from Canadian sources (box 13), capital gains dividends
     * (box 18), actual eligible dividends (box 24), and actual dividends other than eligible dividends (box 10).
     */
    @Builder(toBuilder = true)
    public record T5Slip(
            BigDecimal interest,
            BigDecimal capitalGainsDividends,
            BigDecimal eligibleDividends,
            BigDecimal nonEligibleDividends,
            BigDecimal foreignIncome,
            BigDecimal foreignTaxPaid) {

        public T5Slip {
            interest = interest == null ? BigDecimal.ZERO : interest;
            foreignIncome = foreignIncome == null ? BigDecimal.ZERO : foreignIncome;
            foreignTaxPaid = foreignTaxPaid == null ? BigDecimal.ZERO : foreignTaxPaid;
            capitalGainsDividends = capitalGainsDividends == null ? BigDecimal.ZERO : capitalGainsDividends;
            eligibleDividends = eligibleDividends == null ? BigDecimal.ZERO : eligibleDividends;
            nonEligibleDividends = nonEligibleDividends == null ? BigDecimal.ZERO : nonEligibleDividends;
        }

        public static T5SlipBuilder builder() {
            return new T5SlipBuilder()
                    .interest(BigDecimal.ZERO)
                    .foreignIncome(BigDecimal.ZERO)
                    .foreignTaxPaid(BigDecimal.ZERO)
                    .capitalGainsDividends(BigDecimal.ZERO)
                    .eligibleDividends(BigDecimal.ZERO)
                    .nonEligibleDividends(BigDecimal.ZERO);
        }
    }

    /**
     * One T3 slip (Statement of Trust Income Allocations and Designations): capital gains (box 21, s. 104(21)), foreign
     * non-business income (box 25, s. 104(22)), foreign non-business income tax paid (box 34, s. 104(22.1)), other
     * income (box 26), qualifying pension income included in box 26 (box 31, s. 104(27)), actual eligible dividends
     * (box 49), and actual dividends other than eligible dividends (box 23).
     */
    @Builder(toBuilder = true)
    public record T3Slip(
            BigDecimal capitalGains,
            BigDecimal otherIncome,
            BigDecimal qualifyingPensionIncome,
            BigDecimal eligibleDividends,
            BigDecimal nonEligibleDividends,
            BigDecimal foreignNonBusinessIncome,
            BigDecimal foreignNonBusinessIncomeTaxPaid) {

        public T3Slip {
            capitalGains = capitalGains == null ? BigDecimal.ZERO : capitalGains;
            foreignNonBusinessIncome = foreignNonBusinessIncome == null ? BigDecimal.ZERO : foreignNonBusinessIncome;
            foreignNonBusinessIncomeTaxPaid =
                    foreignNonBusinessIncomeTaxPaid == null ? BigDecimal.ZERO : foreignNonBusinessIncomeTaxPaid;
            otherIncome = otherIncome == null ? BigDecimal.ZERO : otherIncome;
            qualifyingPensionIncome = qualifyingPensionIncome == null ? BigDecimal.ZERO : qualifyingPensionIncome;
            eligibleDividends = eligibleDividends == null ? BigDecimal.ZERO : eligibleDividends;
            nonEligibleDividends = nonEligibleDividends == null ? BigDecimal.ZERO : nonEligibleDividends;
        }

        public static T3SlipBuilder builder() {
            return new T3SlipBuilder()
                    .capitalGains(BigDecimal.ZERO)
                    .foreignNonBusinessIncome(BigDecimal.ZERO)
                    .foreignNonBusinessIncomeTaxPaid(BigDecimal.ZERO)
                    .otherIncome(BigDecimal.ZERO)
                    .qualifyingPensionIncome(BigDecimal.ZERO)
                    .eligibleDividends(BigDecimal.ZERO)
                    .nonEligibleDividends(BigDecimal.ZERO);
        }
    }

    /**
     * A spouse's income while married and not separated in a separation year (ITA s. 118(1)(a) C.1, Taxation Act,
     * 2007 s. 9(3)).
     */
    public record SeparationIncome(
            BigDecimal income, BigDecimal rrspPremiumsWhileMarried, BigDecimal oasPensionWhileMarried) {

        public static SeparationIncome of(BigDecimal income) {
            return new SeparationIncome(income, BigDecimal.ZERO, BigDecimal.ZERO);
        }
    }

    /**
     * A dependant under 18's relationship to the person: their own child; a grandchild or a brother or sister, related
     * (s. 251(6)(a)) but not a child (s. 252(1)); a niece or nephew, not related; a parent or grandparent (s.
     * 118(1)(b)(ii)(D)).
     */
    public enum Relationship {
        CHILD,
        PARENT_OR_GRANDPARENT,
        GRANDCHILD,
        BROTHER_OR_SISTER,
        NIECE_OR_NEPHEW
    }

    /** Who claims a dependant's credit, in a single return ({@code FIRST}) or couple ({@code FIRST}/{@code SECOND}). */
    public enum Claimant {
        FIRST,
        SECOND,
        NOBODY,
        ELSEWHERE
    }

    /** Explicit per-dependant claimants (ITA s. 118(1), (4), s. 118.3(2), s. 70(2)(c); TA 2007 s. 9(4)). */
    @Builder(toBuilder = true)
    public record DependantClaims(
            @Nullable Claimant eligibleDependantClaimant,
            @Nullable Claimant caregiverClaimant,
            @Nullable Claimant disabilityClaimant,
            @Nullable Claimant rightsOrThingsEligibleDependantClaimant,
            @Nullable Claimant provincialEligibleDependantClaimant,
            @Nullable Claimant rightsOrThingsProvincialEligibleDependantClaimant,
            List<Claimant> claimantIds,
            @Nullable List<Claimant> eligibleDependantClaimantIds) {

        public DependantClaims {
            claimantIds = claimantIds == null ? List.of() : List.copyOf(claimantIds);
            eligibleDependantClaimantIds =
                    eligibleDependantClaimantIds == null ? null : List.copyOf(eligibleDependantClaimantIds);
        }

        public static DependantClaimsBuilder builder() {
            return new DependantClaimsBuilder().claimantIds(List.of());
        }
    }

    /**
     * Explicit claims on a final or separate rights-or-things return (ITA s. 70(2)(c), s. 118.93; TA 2007 s. 8 para.
     * 11, s. 9(21)).
     */
    @Builder(toBuilder = true)
    public record SeparateReturnClaims(
            @Nullable BigDecimal disabilityAmount,
            @Nullable BigDecimal disabilityAmountTransferredFromDependant,
            @Nullable BigDecimal allowableMedicalExpenses,
            @Nullable BigDecimal canadaEmploymentAmount,
            @Nullable BigDecimal tuitionAmount,
            @Nullable BigDecimal tuitionTransferredFromChild,
            @Nullable BigDecimal homeBuyersAmount,
            @Nullable BigDecimal adoptionExpenses,
            @Nullable BigDecimal pensionAmount,
            @Nullable BigDecimal cppEiAmounts,
            @Nullable BigDecimal giftsClaimed,
            @Nullable Boolean claimsSpouseAmount,
            @Nullable Boolean claimsProvincialSpouseAmount,
            @Nullable BigDecimal ontarioDisabilityAmount,
            @Nullable BigDecimal ontarioDependantDisabilityAmount,
            @Nullable BigDecimal ontarioMedicalExpenses,
            @Nullable BigDecimal ontarioTuitionAmount,
            @Nullable BigDecimal ontarioAdoptionExpenses,
            @Nullable BigDecimal ontarioPensionAmount,
            @Nullable BigDecimal ontarioCppEiAmounts,
            @Nullable BigDecimal otherPaymentsDeduction,
            @Nullable BigDecimal treatyExemptDeduction,
            @Nullable BigDecimal usSocialSecurityDeduction) {

        public static SeparateReturnClaimsBuilder builder() {
            return new SeparateReturnClaimsBuilder();
        }
    }

    /**
     * An individual's instalment bases for a year, one a tax, each with sections 155 to 156.1 applied to it alone:
     * Part I's (s. 156(3), Reg. 5300), Part I.2's (s. 180.2(6)), Part X.5's (s. 204.94(4)) and the province's (Taxation
     * Act, 2007 s. 115(3)), negative where its s. 84 credits pass its tax (InstalmentsModel.bases).
     */
    public record InstalmentBases(BigDecimal partI, BigDecimal partI2, BigDecimal partX5, BigDecimal provincial) {

        public static final InstalmentBases NONE =
                new InstalmentBases(BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO);

        /** Each tax's base, Part I's first. */
        public List<BigDecimal> each() {
            return List.of(partI, partI2, partX5, provincial);
        }
    }

    /** Kind of medical expense under ITA s. 118.2(2) and TA 2007 s. 9(20). */
    public enum MedicalExpenseKind {
        OTHER,
        ATTENDANT_OR_NURSING_WITH_DTC,
        ATTENDANT_CARE_CAP,
        FULL_TIME_ATTENDANT_AT_HOME,
        NURSING_HOME
    }

    /**
     * One medical expense incurred on a patient (ITA s. 118.2(1) B(d), (2), s. 118.3(1)(c), s. 118.3(1) C(a)(ii)(A)).
     */
    @Builder(toBuilder = true)
    public record MedicalExpense(
            @Nullable Claimant payer, BigDecimal amount, MedicalExpenseKind kind, BigDecimal careOrSupervision) {

        public MedicalExpense {
            amount = amount == null ? BigDecimal.ZERO : amount;
            kind = kind == null ? MedicalExpenseKind.OTHER : kind;
            careOrSupervision = careOrSupervision == null ? BigDecimal.ZERO : careOrSupervision;
        }

        public static MedicalExpense of(@Nullable Claimant payer, BigDecimal amount) {
            return new MedicalExpense(payer, amount, MedicalExpenseKind.OTHER, BigDecimal.ZERO);
        }

        public static MedicalExpense of(@Nullable Claimant payer, BigDecimal amount, MedicalExpenseKind kind) {
            return new MedicalExpense(payer, amount, kind, BigDecimal.ZERO);
        }

        public static MedicalExpense of(
                @Nullable Claimant payer, BigDecimal amount, MedicalExpenseKind kind, BigDecimal careOrSupervision) {
            return new MedicalExpense(payer, amount, kind, careOrSupervision);
        }
    }

    /** Target dependant for a child care payment under T778 Part A (ITA s. 63(1), s. 118.3(1) C(a)). */
    public enum ChildTarget {
        FIRST_CHILD,
        SECOND_CHILD,
        FIRST_ADULT,
        SECOND_ADULT,
        UNKNOWN
    }

    /** One per-child child care expense payment (T778 Part A, ITA s. 63, s. 118.3(1) C(a)(ii)(A)). */
    @Builder(toBuilder = true)
    public record ChildCarePayment(@Nullable ChildTarget target, BigDecimal amount) {

        public ChildCarePayment {
            amount = amount == null ? BigDecimal.ZERO : amount;
        }

        public static ChildCarePayment of(@Nullable ChildTarget target, BigDecimal amount) {
            return new ChildCarePayment(target, amount);
        }
    }

    /**
     * The dependant a {@code childCareExpenses} amount given with no {@code childCarePayments} is paid for, the one
     * fact the request (T778 Part A, a dependant a payment) and the model both read: the first child who is an eligible
     * child by age or infirmity (s. 63(3) (c), "under 16 years of age" at any time in the year, so 16 at its end, or
     * (d)), else the first child, else the adult dependant; none without a dependant.
     */
    public static @Nullable ChildTarget childCareTarget(
            @Nullable Integer childAge,
            boolean childInfirmOrDisabled,
            @Nullable Integer secondChildAge,
            boolean secondChildInfirmOrDisabled,
            boolean adult) {
        if (childAge != null && (childAge <= 16 || childInfirmOrDisabled)) {
            return ChildTarget.FIRST_CHILD;
        }
        if (secondChildAge != null && (secondChildAge <= 16 || secondChildInfirmOrDisabled)) {
            return ChildTarget.SECOND_CHILD;
        }
        if (childAge != null) {
            return ChildTarget.FIRST_CHILD;
        }
        if (secondChildAge != null) {
            return ChildTarget.SECOND_CHILD;
        }
        return adult ? ChildTarget.FIRST_ADULT : null;
    }

    /**
     * The person's child care payments as the request gives them: {@code childCarePayments}, else {@code
     * childCareExpenses} as one payment for {@link #childCareTarget}'s dependant.
     */
    public List<ChildCarePayment> childCarePaymentsAsGiven() {
        if (!childCarePayments.isEmpty() || childCareExpenses.signum() <= 0) {
            return childCarePayments;
        }
        ChildTarget target = childCareTarget(
                childAge,
                childInfirm || childDisabled,
                secondChildAge,
                secondChildInfirm || secondChildDisabled,
                adultDependantIncome != null);
        return target == null ? List.of() : List.of(ChildCarePayment.of(target, childCareExpenses));
    }

    /** Which claimant role this case represents ({@code FIRST} by default). */
    public Claimant claimantSelf() {
        return taxpayer == null ? Claimant.FIRST : taxpayer;
    }

    /** Effective relationship of the first child (defaults to {@code CHILD}). */
    public Relationship effectiveChildRelationship() {
        return childRelationship == null ? Relationship.CHILD : childRelationship;
    }

    /** Effective relationship of the second child (defaults to {@code CHILD}). */
    public Relationship effectiveSecondChildRelationship() {
        return secondChildRelationship == null ? Relationship.CHILD : secondChildRelationship;
    }

    /** Effective relationship of the first adult dependant (defaults to {@code PARENT_OR_GRANDPARENT}). */
    public Relationship effectiveAdultRelationship() {
        return adultDependantRelationship == null ? Relationship.PARENT_OR_GRANDPARENT : adultDependantRelationship;
    }

    /** Effective relationship of the second adult dependant (defaults to {@code PARENT_OR_GRANDPARENT}). */
    public Relationship effectiveSecondAdultRelationship() {
        return secondAdultDependantRelationship == null
                ? Relationship.PARENT_OR_GRANDPARENT
                : secondAdultDependantRelationship;
    }

    /** Whether the first adult dependant is infirm (defaults to {@code true}). */
    public boolean effectiveAdultInfirm() {
        return adultDependantInfirm == null || adultDependantInfirm;
    }

    /** Whether the second adult dependant is infirm (defaults to {@code true}). */
    public boolean effectiveSecondAdultInfirm() {
        return secondAdultDependantInfirm == null || secondAdultDependantInfirm;
    }

    /** The first child is the person's own (s. 252(1)): s. 118(1)(b.1). */
    public boolean ownChild() {
        return effectiveChildRelationship() == Relationship.CHILD;
    }

    /** The second child is the person's own (s. 252(1)): s. 118(1)(b.1). */
    public boolean secondChildOwn() {
        return effectiveSecondChildRelationship() == Relationship.CHILD;
    }

    /**
     * The first child isn't related to the person (s. 251(6)): can't be their eligible dependant (s. 118(1)(b)(ii)(C)).
     */
    public boolean childUnrelated() {
        return effectiveChildRelationship() == Relationship.NIECE_OR_NEPHEW;
    }

    /** The second child isn't related to the person (s. 251(6)). */
    public boolean secondChildUnrelated() {
        return effectiveSecondChildRelationship() == Relationship.NIECE_OR_NEPHEW;
    }

    /** The infirm adult's age at the end of the year: none given, 80. */
    public int adultDependantAge() {
        return adultDependantAgeAtYearEnd == null ? 80 : adultDependantAgeAtYearEnd;
    }

    public BigDecimal inflationIn(int year) {
        return inflationByYear.getOrDefault(year, inflation);
    }

    /** Wage growth rate for CPP YMPE / EI maximum insurable earnings: {@code wages} when set, else {@link #inflationIn}. */
    public BigDecimal wageInflationIn(int year) {
        if (wageInflation == null && wageInflationByYear.isEmpty()) {
            return inflationIn(year);
        }
        return wageInflationByYear.getOrDefault(year, wageInflation != null ? wageInflation : inflation);
    }

    /**
     * Months of marriage or common-law partnership in the year for s. 60.03(1) B: explicit {@code monthsMarried} when
     * below 12, else derived from {@code unionDate} if in {@code year}, else 12.
     */
    public int effectiveMonthsMarried() {
        if (monthsMarried < 12) {
            return monthsMarried;
        }
        if (unionDate != null && unionDate.getYear() == year) {
            return 13 - unionDate.getMonthValue();
        }
        return 12;
    }

    /** Whether the spouses began living together/marrying in the year after January 1 (s. 118(1)(b)(i)(A), (b.1)). */
    public boolean joinedInYear() {
        return unionDate != null && unionDate.isAfter(LocalDate.of(year, 1, 1));
    }

    /** T691 Part 8 line 1: the additional taxes carried in, together. */
    public BigDecimal minimumTaxCarryover() {
        return minimumTaxCarryovers.values().stream().reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    public static PersonalTaxCaseBuilder nothing() {
        return builder()
                .year(2026)
                .age(40)
                .employmentIncome(BigDecimal.ZERO)
                .employmentExpenses(BigDecimal.ZERO)
                .unionDues(BigDecimal.ZERO)
                .commissionEmployeeExpenses(BigDecimal.ZERO)
                .baseCppContributions(BigDecimal.ZERO)
                .enhancedCppContributions(BigDecimal.ZERO)
                .eiPremiums(BigDecimal.ZERO)
                .pensionIncome(BigDecimal.ZERO)
                .oasPension(BigDecimal.ZERO)
                .cppBenefits(BigDecimal.ZERO)
                .otherIncome(BigDecimal.ZERO)
                .rentalIncome(BigDecimal.ZERO)
                .nonCapitalLosses(Map.of())
                .netCapitalLosses(Map.of())
                .minimumTaxCarryovers(Map.of())
                .interest(BigDecimal.ZERO)
                .eligibleDividends(BigDecimal.ZERO)
                .nonEligibleDividends(BigDecimal.ZERO)
                .capitalGains(BigDecimal.ZERO)
                .giftedSecuritiesCapitalGains(BigDecimal.ZERO)
                .rrspDeduction(BigDecimal.ZERO)
                .splitPensionReceived(BigDecimal.ZERO)
                .splitPensionDeducted(BigDecimal.ZERO)
                .transferFromSpouse(BigDecimal.ZERO)
                .ontarioTransferFromSpouse(BigDecimal.ZERO)
                .childNetIncome(BigDecimal.ZERO)
                .secondChildNetIncome(BigDecimal.ZERO)
                .donations(BigDecimal.ZERO)
                .foreignIncome(BigDecimal.ZERO)
                .foreignTaxPaid(BigDecimal.ZERO)
                .foreignTaxDeducted(BigDecimal.ZERO)
                .splitEligibleDividends(BigDecimal.ZERO)
                .splitNonEligibleDividends(BigDecimal.ZERO)
                .splitOtherIncome(BigDecimal.ZERO)
                .adoptionExpenses(BigDecimal.ZERO)
                .adoptionReimbursements(BigDecimal.ZERO)
                .homeBuyersAmount(BigDecimal.ZERO)
                .tuitionFees(BigDecimal.ZERO)
                .tuitionCarriedForward(BigDecimal.ZERO)
                .ontarioTuitionCarriedForward(BigDecimal.ZERO)
                .tuitionDesignated(BigDecimal.ZERO)
                .tuitionFromChild(BigDecimal.ZERO)
                .childCareExpenses(BigDecimal.ZERO)
                .medicalExpenses(BigDecimal.ZERO)
                .rightsOrThingsInEmployment(BigDecimal.ZERO)
                .spouseSplitIncome(BigDecimal.ZERO)
                .employmentOwedAtDeath(BigDecimal.ZERO)
                .inflation(BigDecimal.ZERO)
                .nonCapitalLossCarriedBack(List.of())
                .netCapitalLossCarriedBack(List.of())
                .rrifPayments(BigDecimal.ZERO)
                .splitNonEligiblePensionReceived(BigDecimal.ZERO)
                .carryingCharges(BigDecimal.ZERO)
                .foreignCarryingCharges(BigDecimal.ZERO)
                .shareholderLoanRepaid(BigDecimal.ZERO)
                .rrspIncome(BigDecimal.ZERO)
                .netFederalSupplements(BigDecimal.ZERO)
                .usSocialSecurityBenefits(BigDecimal.ZERO)
                .usSocialSecurityStateTaxPaid(BigDecimal.ZERO)
                .usSocialSecurityBenefitsStateTaxed(BigDecimal.ZERO)
                .cppDisabilityBenefits(BigDecimal.ZERO)
                .donationsCarriedForward(Map.of())
                .ownGifts(BigDecimal.ZERO)
                .ownGiftsCarriedForward(Map.of())
                .weeksSupportingPersonUnavailable(0)
                .monthsMarried(12)
                .spouseChildCareDeduction(BigDecimal.ZERO)
                .basicAdvancedWorkersBenefit(BigDecimal.ZERO)
                .advancedWorkersBenefitDisabilitySupplement(BigDecimal.ZERO)
                .incomeTaxDeducted(BigDecimal.ZERO)
                .cppOverpayment(BigDecimal.ZERO)
                .eiOverpayment(BigDecimal.ZERO)
                .instalmentsPaid(BigDecimal.ZERO)
                .instalmentBasesLastYear(InstalmentBases.NONE)
                .instalmentBasesYearBefore(InstalmentBases.NONE)
                .netTaxOwingLastYear(BigDecimal.ZERO)
                .netTaxOwingYearBefore(BigDecimal.ZERO)
                .t5Slips(List.of())
                .t3Slips(List.of())
                .ownMedicalExpenses(List.of())
                .spouseMedicalExpenses(List.of())
                .firstChildMedicalExpenses(List.of())
                .secondChildMedicalExpenses(List.of())
                .firstAdultMedicalExpenses(List.of())
                .secondAdultMedicalExpenses(List.of())
                .childCarePayments(List.of())
                .spouseChildCarePayments(List.of())
                .spouseChildCareExpenses(BigDecimal.ZERO)
                .disabilitySupportsDeduction(BigDecimal.ZERO)
                .movingExpenses(BigDecimal.ZERO)
                .fhsaOtherIncome(BigDecimal.ZERO)
                .fhsaDeduction(BigDecimal.ZERO)
                .wageInflationByYear(Map.of())
                .t4Slips(List.of());
    }
}
