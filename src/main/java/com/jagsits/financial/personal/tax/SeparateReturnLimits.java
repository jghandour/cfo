package com.jagsits.financial.personal.tax;

import static com.jagsits.financial.common.Maps.getRequired;

import com.jagsits.financial.common.*;
import com.jagsits.financial.common.form.Precision;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.common.reference.IndexedByYear;
import com.jagsits.financial.personal.tax.PersonalTaxEngine.Household;
import com.jagsits.financial.personal.tax.RightsOrThingsReturns.Shared;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Year;
import java.util.*;
import lombok.Builder;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;

/**
 * The final return's and the separate return of rights or things' claims as given, refused past what each may deduct
 * and past the two returns' credits together against one return with no separate return filed (s. 118.93 and the
 * province's counterpart). One per engine, over its tables; the returns asked back of the engine ({@link
 * RightsOrThingsReturns.Work}). It refuses on filing, where the returns' entitlements are worked out; {@link
 * ClaimRefusals} and {@link LimitRefusals} refuse the request's fields before the year is filed.
 */
@RequiredArgsConstructor
final class SeparateReturnLimits {

    private final IndexedByYear<TaxTables.Federal> federalTables;
    private final ByProvince<ProvincialTax> provinces;
    private final RightsOrThingsReturns.Work work;

    @Builder
    record Validation(
            Year year,
            PersonId id,
            TaxpayerIncome givenIncome,
            TaxpayerIncome separateClaims,
            PersonalTax finalReturn,
            PersonalTax separateReturn,
            Household household,
            Money householdDonations,
            Money poolUsedByEarlierSeparate,
            Money poolUsedByOtherSeparate,
            boolean validateFiled,
            Shared sharedLeft,
            InflationIndex inflation) {}

    /**
     * Validates explicit {@code finalReturnClaims} and {@code rightsOrThingsReturn.claims}: each line against its
     * return's entitlement, and the two returns' combined credits against one return with no separate return filed
     * (ITA s. 118.93 and the province's counterpart, holding the final return's s. 20(12) deduction as filed).
     */
    void validateSeparateReturnClaims(Validation v) {
        var violations = new ArrayList<FinalReturnClaimsPastEntitlement.Violation>();
        var fc = v.givenIncome().separateReturns().finalReturnClaims();
        var rc = v.givenIncome().separateReturns().rightsOrThingsClaims();
        var deceasedFinal = getRequired(v.household().claimed(), v.id());
        var federal = federalTables.forYear(v.year(), v.inflation());
        var province = provinces.get(deceasedFinal.province());
        var baseFinal = fc != null || (rc != null && !Section110Line.given(rc).isEmpty())
                ? RightsOrThingsReturns.withFiledForeignTaxDeduction(deceasedFinal, v.finalReturn())
                : null;
        var fullFinal = baseFinal == null ? null : fullFinalReturn(v, baseFinal);
        checkFinalReturnClaims(v, baseFinal, fullFinal, fc, violations);
        Money maxGiftsAvailable = RightsOrThingsReturns.maxGiftsAvailable(
                v.id(),
                v.household().claimed(),
                v.household().taxes(),
                v.householdDonations(),
                v.poolUsedByOtherSeparate());
        var oneReturn = oneReturnCounterfactual(v, deceasedFinal, maxGiftsAvailable);
        checkSeparateReturnClaims(v, federal, oneReturn, fullFinal, maxGiftsAvailable, violations);
        // Cross-return credit-total caps: ITA s. 118.93 and provincial counterpart. They cap the amounts deductible,
        // and a line refused past what its return may deduct is none: the request with it read as not given (nil) works
        // the caps (the second reading), so they aren't worked on it here.
        if (!violations.isEmpty()) {
            throw new FinalReturnClaimsPastEntitlement(v.id(), violations);
        }
        checkCrossReturnCaps(v, federal, province, oneReturn, maxGiftsAvailable, violations);
        if (!violations.isEmpty()) {
            throw new FinalReturnClaimsPastEntitlement(v.id(), violations);
        }
    }

    /**
     * Final return per-line entitlements (worked with no caps on finalReturn's own income and claims; tuition is checked
     * with the other lines as the final return claims them, given or the request's default, so moving earlier s. 118.93
     * credits off lawfully widens tuition room).
     */
    private PersonalTax fullFinalReturn(Validation v, TaxpayerIncome baseFinal) {
        return work.returns(v.year(), v.inflation())
                .of(baseFinal.toBuilder()
                        .separateReturns(baseFinal.separateReturns().toBuilder()
                                .federalLineCaps(TaxpayerIncome.LineCaps.NONE)
                                .provincialLineCaps(TaxpayerIncome.LineCaps.NONE)
                                .section110Caps(TaxpayerIncome.Section110Caps.NONE)
                                .build())
                        .build());
    }

    private void checkFinalReturnClaims(
            Validation v,
            @Nullable TaxpayerIncome baseFinal,
            @Nullable PersonalTax fullFinal,
            PersonalTaxRequest.@Nullable SeparateReturnClaims fc,
            List<FinalReturnClaimsPastEntitlement.Violation> violations) {
        if (fc == null || baseFinal == null || fullFinal == null) {
            return;
        }
        PersonalTax fullFinalTuition = fc.findTuitionAmount().isPresent()
                        || fc.findProvincialTuitionAmount().isPresent()
                ? work.returns(v.year(), v.inflation())
                        .of(baseFinal.toBuilder()
                                .separateReturns(baseFinal.separateReturns().toBuilder()
                                        .federalLineCaps(baseFinal.separateReturns().federalLineCaps().toBuilder()
                                                .tuition(null)
                                                .build())
                                        .provincialLineCaps(baseFinal.separateReturns().provincialLineCaps().toBuilder()
                                                .tuition(null)
                                                .build())
                                        .build())
                                .build())
                : fullFinal;
        var ret = RefusedField.ClaimsReturn.FINAL_RETURN;
        checkLine(
                violations,
                RefusedField.ReturnLine.of(ret, RefusedField.ClaimsLine.DISABILITY_AMOUNT),
                fc.findDisabilityAmount().orElse(null),
                fullFinal.federalCredits().disability());
        checkLine(
                violations,
                RefusedField.ReturnLine.of(ret, RefusedField.ClaimsLine.DISABILITY_AMOUNT_TRANSFERRED_FROM_DEPENDANT),
                fc.findDisabilityAmountTransferredFromDependant().orElse(null),
                fullFinal.federalCredits().dependantDisability());
        checkLine(
                violations,
                RefusedField.ReturnLine.of(ret, RefusedField.ClaimsLine.ALLOWABLE_MEDICAL_EXPENSES),
                fc.findAllowableMedicalExpenses().orElse(null),
                fullFinal.federalCredits().medicalExpenses());
        checkLine(
                violations,
                RefusedField.ReturnLine.of(ret, RefusedField.ClaimsLine.CANADA_EMPLOYMENT_AMOUNT),
                fc.findCanadaEmploymentAmount().orElse(null),
                fullFinal.federalCredits().canadaEmployment());
        checkLine(
                violations,
                RefusedField.ReturnLine.of(ret, RefusedField.ClaimsLine.TUITION_AMOUNT),
                fc.findTuitionAmount().orElse(null),
                fullFinalTuition.federalCredits().tuition());
        checkLine(
                violations,
                RefusedField.ReturnLine.of(ret, RefusedField.ClaimsLine.TUITION_TRANSFERRED_FROM_CHILD),
                fc.findTuitionTransferredFromChild().orElse(null),
                fullFinal.federalCredits().tuitionFromChildren());
        checkLine(
                violations,
                RefusedField.ReturnLine.of(ret, RefusedField.ClaimsLine.HOME_BUYERS_AMOUNT),
                fc.findHomeBuyersAmount().orElse(null),
                fullFinal.federalCredits().homeBuyers());
        checkLine(
                violations,
                RefusedField.ReturnLine.of(ret, RefusedField.ClaimsLine.ADOPTION_EXPENSES),
                fc.findAdoptionExpenses().orElse(null),
                fullFinal.federalCredits().adoptionExpenses());
        checkLine(
                violations,
                RefusedField.ReturnLine.of(ret, RefusedField.ClaimsLine.PENSION_AMOUNT),
                fc.findPensionAmount().orElse(null),
                fullFinal.federalCredits().pension());
        checkLine(
                violations,
                RefusedField.ReturnLine.of(ret, RefusedField.ClaimsLine.CPP_EI_AMOUNTS),
                fc.findCppEiAmounts().orElse(null),
                fullFinal
                        .federalCredits()
                        .cppContributions()
                        .plus(fullFinal.federalCredits().selfEmployedCppContributions())
                        .plus(fullFinal.federalCredits().eiPremiums()));
        checkLine(
                violations,
                RefusedField.ReturnLine.of(ret, RefusedField.ClaimsLine.PROVINCIAL_DISABILITY_AMOUNT),
                fc.findProvincialDisabilityAmount().orElse(null),
                fullFinal.provincial().ownDisabilityAmount());
        checkLine(
                violations,
                RefusedField.ReturnLine.of(
                        ret, RefusedField.ClaimsLine.PROVINCIAL_DISABILITY_AMOUNT_TRANSFERRED_FROM_DEPENDANT),
                fc.findProvincialDisabilityAmountTransferredFromDependant().orElse(null),
                fullFinal.provincial().dependantDisabilityAmount());
        checkLine(
                violations,
                RefusedField.ReturnLine.of(ret, RefusedField.ClaimsLine.PROVINCIAL_ALLOWABLE_MEDICAL_EXPENSES),
                fc.findProvincialAllowableMedicalExpenses().orElse(null),
                fullFinal.provincial().medicalExpenseAmount());
        checkLine(
                violations,
                RefusedField.ReturnLine.of(ret, RefusedField.ClaimsLine.PROVINCIAL_TUITION_AMOUNT),
                fc.findProvincialTuitionAmount().orElse(null),
                fullFinalTuition.provincial().tuitionClaimed());
        checkLine(
                violations,
                RefusedField.ReturnLine.of(ret, RefusedField.ClaimsLine.PROVINCIAL_ADOPTION_EXPENSES),
                fc.findProvincialAdoptionExpenses().orElse(null),
                fullFinal.provincial().adoptionExpensesAmount());
        checkLine(
                violations,
                RefusedField.ReturnLine.of(ret, RefusedField.ClaimsLine.PROVINCIAL_PENSION_AMOUNT),
                fc.findProvincialPensionAmount().orElse(null),
                fullFinal.provincial().pensionAmount());
        checkLine(
                violations,
                RefusedField.ReturnLine.of(ret, RefusedField.ClaimsLine.PROVINCIAL_CPP_EI_AMOUNTS),
                fc.findProvincialCppEiAmounts().orElse(null),
                fullFinal.provincial().cppEiAmounts());
        checkSection110Lines(violations, ret, fc, fullFinal);
    }

    /** One-return counterfactual ("if no separate returns were filed"), holding filed s. 20(12) deduction. */
    private PersonalTax oneReturnCounterfactual(Validation v, TaxpayerIncome deceasedFinal, Money maxGiftsAvailable) {
        var oneBase = RightsOrThingsReturns.withFiledForeignTaxDeduction(deceasedFinal, v.finalReturn());
        var oneReturnInput = oneBase.toBuilder()
                .separateReturns(oneBase.separateReturns().toBuilder()
                        .federalLineCaps(TaxpayerIncome.LineCaps.NONE)
                        .provincialLineCaps(TaxpayerIncome.LineCaps.NONE)
                        .section110Caps(TaxpayerIncome.Section110Caps.NONE)
                        .build())
                .elections(oneBase.elections().withGifts(Claim.LeftOut.LEFT_OUT))
                // "Could be deducted": the most the gifts' rule claims, on the pure path too.
                .rules(Objects.requireNonNullElse(deceasedFinal.rules(), ReturnRules.DEFAULT))
                .claims(oneBase.claims().withDonations(maxGiftsAvailable))
                .lines(oneBase.lines().toBuilder()
                        .employmentIncome(oneBase.lines()
                                .employmentIncome()
                                .plus(v.givenIncome().separateReturns().rightsOrThings()))
                        .build())
                .build();
        return work.returns(v.year(), v.inflation()).of(oneReturnInput);
    }

    private void checkSeparateReturnClaims(
            Validation v,
            TaxTables.Federal federal,
            PersonalTax oneReturn,
            @Nullable PersonalTax fullFinal,
            Money maxGiftsAvailable,
            List<FinalReturnClaimsPastEntitlement.Violation> violations) {
        var rc = v.givenIncome().separateReturns().rightsOrThingsClaims();
        if (rc == null) {
            return;
        }
        var deceasedFinal = getRequired(v.household().claimed(), v.id());
        Money owed = v.givenIncome().separateReturns().rightsOrThings();
        var separateIncome = RightsOrThingsReturns.separateReturnIncome(
                owed,
                v.separateClaims(),
                deceasedFinal,
                v.finalReturn(),
                RightsOrThingsReturns.SeparateCaps.NONE,
                RightsOrThingsReturns.SeparateGifts.NONE);
        var fullSeparate = work.tax(v.year(), separateIncome, v.inflation());
        PersonalTax fullSeparateTuition = rc.findTuitionAmount().isPresent()
                        || rc.findProvincialTuitionAmount().isPresent()
                ? work.tax(
                        v.year(),
                        RightsOrThingsReturns.separateReturnIncome(
                                owed,
                                v.separateClaims(),
                                deceasedFinal,
                                v.finalReturn(),
                                RightsOrThingsReturns.SeparateCaps.builder()
                                        .federal(
                                                SeparateReturnEntitlements.separateFederalCaps(v.sharedLeft(), rc)
                                                        .toBuilder()
                                                        .tuition(null)
                                                        .build())
                                        .provincial(
                                                SeparateReturnEntitlements.separateProvincialCaps(v.sharedLeft(), rc)
                                                        .toBuilder()
                                                        .tuition(null)
                                                        .build())
                                        .build(),
                                RightsOrThingsReturns.SeparateGifts.NONE),
                        v.inflation())
                : fullSeparate;
        var ret = RefusedField.ClaimsReturn.RIGHTS_OR_THINGS_RETURN;
        checkLine(
                violations,
                RefusedField.ReturnLine.of(ret, RefusedField.ClaimsLine.DISABILITY_AMOUNT),
                rc.findDisabilityAmount().orElse(null),
                oneReturn.federalCredits().disability());
        checkLine(
                violations,
                RefusedField.ReturnLine.of(ret, RefusedField.ClaimsLine.DISABILITY_AMOUNT_TRANSFERRED_FROM_DEPENDANT),
                rc.findDisabilityAmountTransferredFromDependant().orElse(null),
                oneReturn.federalCredits().dependantDisability());
        checkLine(
                violations,
                RefusedField.ReturnLine.of(ret, RefusedField.ClaimsLine.ALLOWABLE_MEDICAL_EXPENSES),
                rc.findAllowableMedicalExpenses().orElse(null),
                fullSeparate.federalCredits().medicalExpenses());
        checkLine(
                violations,
                RefusedField.ReturnLine.of(ret, RefusedField.ClaimsLine.CANADA_EMPLOYMENT_AMOUNT),
                rc.findCanadaEmploymentAmount().orElse(null),
                Schedule1.canadaEmploymentEntitled(federal, separateIncome));
        checkLine(
                violations,
                RefusedField.ReturnLine.of(ret, RefusedField.ClaimsLine.TUITION_AMOUNT),
                rc.findTuitionAmount().orElse(null),
                fullSeparateTuition.federalCredits().tuition());
        checkLine(
                violations,
                RefusedField.ReturnLine.of(ret, RefusedField.ClaimsLine.TUITION_TRANSFERRED_FROM_CHILD),
                rc.findTuitionTransferredFromChild().orElse(null),
                oneReturn.federalCredits().tuitionFromChildren());
        checkLine(
                violations,
                RefusedField.ReturnLine.of(ret, RefusedField.ClaimsLine.HOME_BUYERS_AMOUNT),
                rc.findHomeBuyersAmount().orElse(null),
                oneReturn.federalCredits().homeBuyers());
        checkLine(
                violations,
                RefusedField.ReturnLine.of(ret, RefusedField.ClaimsLine.ADOPTION_EXPENSES),
                rc.findAdoptionExpenses().orElse(null),
                oneReturn.federalCredits().adoptionExpenses());
        checkLine(
                violations,
                RefusedField.ReturnLine.of(ret, RefusedField.ClaimsLine.PENSION_AMOUNT),
                rc.findPensionAmount().orElse(null),
                oneReturn.federalCredits().pension());
        checkLine(
                violations,
                RefusedField.ReturnLine.of(ret, RefusedField.ClaimsLine.CPP_EI_AMOUNTS),
                rc.findCppEiAmounts().orElse(null),
                oneReturn
                        .federalCredits()
                        .cppContributions()
                        .plus(oneReturn.federalCredits().selfEmployedCppContributions())
                        .plus(oneReturn.federalCredits().eiPremiums()));
        checkLine(
                violations,
                RefusedField.ReturnLine.of(ret, RefusedField.ClaimsLine.GIFTS_CLAIMED),
                rc.findGiftsClaimed().orElse(null),
                v.finalReturn().netIncome().atLeastZero().min(maxGiftsAvailable));
        checkLine(
                violations,
                RefusedField.ReturnLine.of(ret, RefusedField.ClaimsLine.PROVINCIAL_DISABILITY_AMOUNT),
                rc.findProvincialDisabilityAmount().orElse(null),
                oneReturn.provincial().ownDisabilityAmount());
        checkLine(
                violations,
                RefusedField.ReturnLine.of(
                        ret, RefusedField.ClaimsLine.PROVINCIAL_DISABILITY_AMOUNT_TRANSFERRED_FROM_DEPENDANT),
                rc.findProvincialDisabilityAmountTransferredFromDependant().orElse(null),
                oneReturn.provincial().dependantDisabilityAmount());
        checkLine(
                violations,
                RefusedField.ReturnLine.of(ret, RefusedField.ClaimsLine.PROVINCIAL_ALLOWABLE_MEDICAL_EXPENSES),
                rc.findProvincialAllowableMedicalExpenses().orElse(null),
                fullSeparate.provincial().medicalExpenseAmount());
        checkLine(
                violations,
                RefusedField.ReturnLine.of(ret, RefusedField.ClaimsLine.PROVINCIAL_TUITION_AMOUNT),
                rc.findProvincialTuitionAmount().orElse(null),
                fullSeparateTuition.provincial().tuitionClaimed());
        checkLine(
                violations,
                RefusedField.ReturnLine.of(ret, RefusedField.ClaimsLine.PROVINCIAL_ADOPTION_EXPENSES),
                rc.findProvincialAdoptionExpenses().orElse(null),
                oneReturn.provincial().adoptionExpensesAmount());
        checkLine(
                violations,
                RefusedField.ReturnLine.of(ret, RefusedField.ClaimsLine.PROVINCIAL_PENSION_AMOUNT),
                rc.findProvincialPensionAmount().orElse(null),
                oneReturn.provincial().pensionAmount());
        checkLine(
                violations,
                RefusedField.ReturnLine.of(ret, RefusedField.ClaimsLine.PROVINCIAL_CPP_EI_AMOUNTS),
                rc.findProvincialCppEiAmounts().orElse(null),
                oneReturn.provincial().cppEiAmounts());
        if (fullFinal != null) {
            checkSection110Lines(violations, ret, rc, fullFinal);
        }
    }

    private void checkCrossReturnCaps(
            Validation v,
            TaxTables.Federal federal,
            ProvincialTax province,
            PersonalTax oneReturn,
            Money maxGiftsAvailable,
            List<FinalReturnClaimsPastEntitlement.Violation> violations) {
        var fc = v.givenIncome().separateReturns().finalReturnClaims();
        var rc = v.givenIncome().separateReturns().rightsOrThingsClaims();
        Money finalGifts = v.finalReturn().findAllowableDonations().orElse(Money.ZERO);
        Money rotGifts = v.separateReturn().findAllowableDonations().orElse(Money.ZERO);
        Money oneGifts = maxGiftsAvailable.min(oneReturn.netIncome().atLeastZero());
        boolean onlyGivenListed =
                !v.validateFiled() && v.poolUsedByOtherSeparate().isGreaterThan(v.poolUsedByEarlierSeparate());
        // The separate return's gifts tiers read the taxpayer's amount taxable (s. 70(2)(c), s. 118.1(3) D (b)(ii)).
        WorkingMoney totalFedCredits = onlyGivenListed
                ? givenFederalListedCredits(v, federal, fc, rc, finalGifts, rotGifts)
                : federalListedCredits(
                                federal,
                                v.finalReturn(),
                                finalGifts,
                                v.finalReturn().taxableIncome())
                        .plus(federalListedCredits(
                                federal,
                                v.separateReturn(),
                                rotGifts,
                                v.finalReturn().taxableIncome()));
        WorkingMoney maxFedCredits = federalListedCredits(federal, oneReturn, oneGifts, oneReturn.taxableIncome());
        WorkingMoney fedExcess = totalFedCredits.minus(maxFedCredits);
        if (fedExcess.isGreaterThan(SEPARATE_RETURN_CAP_EPSILON)) {
            violations.add(FinalReturnClaimsPastEntitlement.Violation.builder()
                    .field(RefusedField.TaxpayerField.RIGHTS_OR_THINGS_CLAIMS)
                    .message("the two returns' credits under s. 118.93 come to $"
                            + fedExcess.toMoney(Precision.CENTS, RoundingMode.HALF_UP)
                            + " more than the total with no separate return")
                    .build());
        }
        WorkingMoney totalProvCredits = onlyGivenListed
                ? givenProvincialListedCredits(v, province, fc, rc, finalGifts, rotGifts)
                : province.separateReturnListedCredits(
                                v.year(), v.inflation(), v.finalReturn().provincial(), finalGifts)
                        .plus(province.separateReturnListedCredits(
                                v.year(), v.inflation(), v.separateReturn().provincial(), rotGifts));
        WorkingMoney maxProvCredits =
                province.separateReturnListedCredits(v.year(), v.inflation(), oneReturn.provincial(), oneGifts);
        WorkingMoney provExcess = totalProvCredits.minus(maxProvCredits);
        if (provExcess.isGreaterThan(SEPARATE_RETURN_CAP_EPSILON)) {
            violations.add(FinalReturnClaimsPastEntitlement.Violation.builder()
                    .field(RefusedField.TaxpayerField.RIGHTS_OR_THINGS_CLAIMS)
                    .message("the two returns' provincial credits under " + province.separateReturnCapStatute()
                            + " come to $" + provExcess.toMoney(Precision.CENTS, RoundingMode.HALF_UP)
                            + " more than the total with no separate return")
                    .build());
        }
        Money totalS110 = Section110Line.total(v.finalReturn()).plus(Section110Line.total(v.separateReturn()));
        Money maxS110 = Section110Line.total(oneReturn);
        if (totalS110.isGreaterThan(maxS110)) {
            violations.add(FinalReturnClaimsPastEntitlement.Violation.builder()
                    .field(RefusedField.TaxpayerField.RIGHTS_OR_THINGS_CLAIMS)
                    .message("the two returns' deductions under s. 114.2 come to $"
                            + totalS110.minus(maxS110)
                            + " more than the total with no separate return")
                    .build());
        }
    }

    private static void checkSection110Lines(
            List<FinalReturnClaimsPastEntitlement.Violation> violations,
            RefusedField.ClaimsReturn ret,
            PersonalTaxRequest.SeparateReturnClaims claims,
            PersonalTax fullFinal) {
        checkLine(
                violations,
                RefusedField.ReturnLine.of(ret, RefusedField.ClaimsLine.OTHER_PAYMENTS_DEDUCTION),
                claims.findOtherPaymentsDeduction().orElse(null),
                Section110Line.OTHER_PAYMENTS.of(fullFinal));
        checkLine(
                violations,
                RefusedField.ReturnLine.of(ret, RefusedField.ClaimsLine.TREATY_EXEMPT_DEDUCTION),
                claims.findTreatyExemptDeduction().orElse(null),
                Section110Line.TREATY_EXEMPT.of(fullFinal));
        checkLine(
                violations,
                RefusedField.ReturnLine.of(ret, RefusedField.ClaimsLine.US_SOCIAL_SECURITY_DEDUCTION),
                claims.findUsSocialSecurityDeduction().orElse(null),
                Section110Line.US_SOCIAL_SECURITY.of(fullFinal));
    }

    private static final WorkingMoney SEPARATE_RETURN_CAP_EPSILON = WorkingMoney.of(new BigDecimal("1E-9"));

    private static WorkingMoney federalListedCredits(
            TaxTables.Federal federal, PersonalTax ret, Money gifts, Money amountTaxable) {
        WorkingMoney base = ret.federalCredits()
                .sum(CreditAmounts.SEPARATE_RETURN_LISTED)
                .toWorking()
                .times(federal.getCreditRate());
        return base.plus(federalGiftsCredit(federal, gifts, amountTaxable));
    }

    private static WorkingMoney givenFederalListedCredits(
            Validation v,
            TaxTables.Federal federal,
            PersonalTaxRequest.@Nullable SeparateReturnClaims fc,
            PersonalTaxRequest.@Nullable SeparateReturnClaims rc,
            Money finalGifts,
            Money rotGifts) {
        var finalReturn = v.finalReturn();
        var separateReturn = v.separateReturn();
        Money listed = Money.sum(ListedLine.given(fc, true).values())
                .plus(finalReturn.federalCredits().tuition())
                .plus(finalReturn.federalCredits().tuitionFromChildren())
                .plus(Money.sum(ListedLine.given(rc, true).values()))
                .plus(separateReturn.federalCredits().tuition())
                .plus(separateReturn.federalCredits().tuitionFromChildren());
        return listed.toWorking()
                .times(federal.getCreditRate())
                .plus(federalGiftsCredit(federal, finalGifts, finalReturn.taxableIncome()))
                .plus(federalGiftsCredit(federal, rotGifts, finalReturn.taxableIncome()));
    }

    private static WorkingMoney givenProvincialListedCredits(
            Validation v,
            ProvincialTax province,
            PersonalTaxRequest.@Nullable SeparateReturnClaims fc,
            PersonalTaxRequest.@Nullable SeparateReturnClaims rc,
            Money finalGifts,
            Money rotGifts) {
        Money listed = Money.sum(ListedLine.given(fc, false).values())
                .plus(v.finalReturn().provincial().tuitionClaimed())
                .plus(Money.sum(ListedLine.given(rc, false).values()))
                .plus(v.separateReturn().provincial().tuitionClaimed());
        return listed.toWorking()
                .times(province.tables(v.year(), v.inflation()).getCreditRate())
                .plus(province.separateReturnGiftsCredit(v.year(), v.inflation(), finalGifts))
                .plus(province.separateReturnGiftsCredit(v.year(), v.inflation(), rotGifts));
    }

    /**
     * s. 118.1(3)'s credit on {@code gifts} claimed on a return whose tiers read {@code amountTaxable} (D (b)(ii)), as
     * s. 118.93's total counts it.
     */
    static WorkingMoney federalGiftsCredit(TaxTables.Federal federal, Money gifts, Money amountTaxable) {
        var donations = federal.getCredits().getDonations();
        Money firstTier = gifts.min(donations.getFirstTier());
        Money above = gifts.minus(firstTier).atLeastZero();
        var highRate = donations.getHighIncomeRate();
        Money topBracketFrom = federal.getBrackets().getLast().getFrom();
        Money inTop = highRate == null
                ? Money.ZERO
                : above.min(amountTaxable.minus(topBracketFrom).atLeastZero());
        Money rest = above.minus(inTop).atLeastZero();
        return firstTier
                .toWorking()
                .times(federal.getCreditRate())
                .plus(highRate == null ? WorkingMoney.ZERO : inTop.toWorking().times(highRate))
                .plus(rest.toWorking().times(donations.getAboveFirstTierRate()));
    }

    private static void checkLine(
            List<FinalReturnClaimsPastEntitlement.Violation> violations,
            RefusedField.ReturnLine line,
            @Nullable Money claimed,
            Money may) {
        if (claimed != null && claimed.isGreaterThan(may)) {
            violations.add(FinalReturnClaimsPastEntitlement.Violation.builder()
                    .field(line)
                    .message("must be at most what the return may deduct: $" + may)
                    .most(may)
                    .build());
        }
    }
}
