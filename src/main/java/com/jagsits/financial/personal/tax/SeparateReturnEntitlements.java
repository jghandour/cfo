package com.jagsits.financial.personal.tax;

import static com.jagsits.financial.common.Maps.getRequired;

import com.jagsits.financial.common.*;
import com.jagsits.financial.common.id.PersonId;
import com.jagsits.financial.personal.tax.RightsOrThingsReturns.Shared;
import java.util.*;
import org.jspecify.annotations.Nullable;

/**
 * What a death's separate return of rights or things may claim, s. 70(2)(c) giving it the deductions the person was
 * entitled to: its options among the spouse amount and the amounts for an eligible dependant, and the caps its lines
 * take from the final return's claims (s. 118.93), federal and the province's.
 */
final class SeparateReturnEntitlements {

    private SeparateReturnEntitlements() {}

    /**
     * The claims the separate return may make, s. 70(2)(c) giving it the deductions the person was entitled to: the
     * final return's, the spouse amount ({@link #withEntitledSpouseClaim}) and each amount for an eligible dependant
     * ({@link #eligibleDependantOptions}). One entitled to more than one of them chooses (s. 118(1)(b)'s opening words:
     * one "who does not claim a deduction ... because of paragraph (a)"; s. 118(4)(a): (a) and (b) for one person), so
     * the separate return claims the one leaving it the least tax, the final return's on a tie. Where the return's
     * claim is given ({@link TaxpayerIncome.SeparateReturns#claimsSpouseAmount}), only that one, none where these
     * returns leave it none.
     */
    // The household's dependants are told apart by instance: two with the same facts are two people.
    @SuppressWarnings("ReferenceEquality")
    static List<TaxpayerIncome> claimOptions(
            PersonId id,
            TaxpayerIncome deceased,
            Map<PersonId, TaxpayerIncome> given,
            PersonalTaxEngine.Household household,
            boolean couple,
            int adultFromAge) {
        var options = new ArrayList<TaxpayerIncome>();
        options.add(deceased);
        withEntitledSpouseClaim(id, deceased, given, household.taxes(), adultFromAge)
                .ifPresent(options::add);
        options.addAll(eligibleDependantOptions(
                id, deceased, household.claimed(), couple, household.dependants(), adultFromAge));
        var claimsSpouseAmount = getRequired(given, id).separateReturns().claimsSpouseAmount();
        if (claimsSpouseAmount == null) {
            if (options.size() > 1) {
                ReturnRules.require(getRequired(given, id).rules(), ReturnRules.SEPARATE_RETURN_CLAIMS);
            }
            return options;
        }
        var dependant = household.dependants().stream()
                .filter(d -> id.equals(d.rightsOrThingsClaimant()))
                .findFirst()
                .orElse(null);
        if (!claimsSpouseAmount && dependant == null) {
            // Claiming neither s. 118(1)(a) nor (b) on the separate return is lawful ("may be deducted").
            return List.of(withNeitherClaim(deceased, adultFromAge));
        }
        return options.stream()
                .filter(o -> claimsSpouseAmount
                        ? o.claims().spouseIncome() != null
                        : o.claims().spouseIncome() == null && o.claims().eligibleDependant() == dependant)
                .limit(1)
                .toList();
    }

    /** The separate return claiming neither s. 118(1)(a) nor (b), preserving entitlements for province / s. 118(1)(e). */
    private static TaxpayerIncome withNeitherClaim(TaxpayerIncome deceased, int adultFromAge) {
        var claims = deceased.claims();
        if (claims.spouseIncome() == null && claims.eligibleDependant() == null) {
            return deceased;
        }
        var barred = new ArrayList<>(claims.barredCaregivers());
        var claimed = claims.eligibleDependant();
        if (claimed != null && infirmAdult(claimed, adultFromAge)) {
            barred.add(claimed);
        }
        return deceased.withClaims(claims.toBuilder()
                .spouseIncome(null)
                .infirmSpouseIncome(null)
                .eligibleDependant(null)
                .entitledSpouseIncome(
                        claims.spouseIncome() != null ? claims.spouseIncome() : claims.entitledSpouseIncome())
                .entitledInfirmSpouseIncome(
                        claims.spouseIncome() != null
                                ? claims.infirmSpouseIncome()
                                : claims.entitledInfirmSpouseIncome())
                .entitledEligibleDependants(entitledOnTheFinalReturn(claims))
                .barredCaregivers(barred)
                .build());
    }

    /**
     * The person's claims with the spouse amount they were entitled to: one who supports their spouse (s. 118(1)(a))
     * and doesn't claim it on the final return may claim it on the separate return, on that return's own basic
     * personal amount (C.01), also where the final return's comes to nothing and so isn't claimed there. Where the
     * final return claimed an eligible dependant, in its place (s. 118(4)(a), the separate return's another person's,
     * s. 70(2)(a)): (a)'s entitlement turns on its facts alone, so a claim of (b) leaves it (s. 70(2)(c)), and the
     * entitlement to (b) stands, keeping an infirm adult's s. 118(1)(d) barred and its (e) excess (s. 118(4)(c)).
     */
    private static Optional<TaxpayerIncome> withEntitledSpouseClaim(
            PersonId id,
            TaxpayerIncome deceased,
            Map<PersonId, TaxpayerIncome> given,
            Map<PersonId, PersonalTax> taxes,
            int adultFromAge) {
        var claims = deceased.claims();
        if (claims.spouseIncome() != null || !deceased.credits().supportsSpouse()) {
            return Optional.empty();
        }
        var claimed = claims.eligibleDependant();
        var barred = new ArrayList<>(claims.barredCaregivers());
        if (claimed != null && infirmAdult(claimed, adultFromAge)) {
            barred.add(claimed);
        }
        return taxes.keySet().stream()
                .filter(spouse -> !spouse.equals(id))
                .findFirst()
                .map(spouse -> {
                    var spouseIncome = getRequired(given, spouse);
                    Money income = spouseIncome
                            .findNetIncomeBeforeSeparation(
                                    getRequired(taxes, spouse).oasRecovery())
                            .orElse(getRequired(taxes, spouse).adjustedIncome());
                    return deceased.withClaims(claims.toBuilder()
                            .spouseIncome(income)
                            .infirmSpouseIncome(spouseIncome.credits().infirm() ? income : null)
                            .eligibleDependant(null)
                            .barredCaregivers(barred)
                            .entitledSpouseIncome(null)
                            .entitledInfirmSpouseIncome(null)
                            // s. 118(4)(a): claiming (a), entitled to (b) for no one.
                            .entitledEligibleDependants(List.of())
                            .build());
                });
    }

    /**
     * The person's claims with each other amount for an eligible dependant they were entitled to (s. 118(1)(b)), (iv)
     * on the separate return's own basic personal amount (D.01), also where the final return's comes to nothing and so
     * isn't claimed there. One claiming no spouse amount on the final return, at some time without a spouse they live
     * with, may claim it for a dependant they qualify for whom nobody else claims it for, and none where another in
     * their home claims it (s. 118(4)(b): "the same person or the same domestic establishment"). For a dependant
     * another in the household qualifies for too only where they agree it is the person's (s. 118(4)(b): {@code
     * agreedEligibleDependant}, which the household's claims choose with the other returns it moves). An infirm
     * adult's only where the person's entitlement already barred their caregiver amount (s. 118(4)(c)), that bar's s.
     * 118(1)(e) excess now the claimed one's, and the one the final return claims barred in turn.
     */
    // The household's dependants are told apart by instance: two with the same facts are two people.
    @SuppressWarnings("ReferenceEquality")
    private static List<TaxpayerIncome> eligibleDependantOptions(
            PersonId id,
            TaxpayerIncome deceased,
            Map<PersonId, TaxpayerIncome> household,
            boolean couple,
            List<ClaimedDependant> dependants,
            int adultFromAge) {
        var claims = deceased.claims();
        if (claims.spouseIncome() != null || !DependantClaimants.withoutSpouseAtSomeTime(deceased, couple)) {
            return List.of();
        }
        var others = household.entrySet().stream()
                .filter(e -> !e.getKey().equals(id))
                .toList();
        var claimedByOthers = others.stream()
                .map(e -> e.getValue().claims().eligibleDependant())
                .filter(Objects::nonNull)
                .toList();
        if (couple && !claimedByOthers.isEmpty()) {
            return List.of();
        }
        var claimed = claims.eligibleDependant();
        var options = new ArrayList<TaxpayerIncome>();
        for (var dependant : dependants) {
            // Given claims govern: the separate return claims (b) for a dependant whose claims are given only
            // where they name this person for it; left out, nobody.
            if (dependant == claimed
                    || (dependant.claimsGiven() && !id.equals(dependant.rightsOrThingsClaimant()))
                    || !DependantClaimants.qualifies(dependant, id, adultFromAge)
                    || claimedByOthers.stream().anyMatch(d -> d == dependant)
                    || (dependant != claims.agreedEligibleDependant()
                            && others.stream()
                                    .anyMatch(e -> e.getValue().claims().spouseIncome() == null
                                            && DependantClaimants.withoutSpouseAtSomeTime(e.getValue(), couple)
                                            && DependantClaimants.qualifies(dependant, e.getKey(), adultFromAge)))
                    || (infirmAdult(dependant, adultFromAge)
                            && claims.barredCaregivers().stream().noneMatch(d -> d == dependant))) {
                continue;
            }
            var barred = new ArrayList<ClaimedDependant>();
            claims.barredCaregivers().stream().filter(d -> d != dependant).forEach(barred::add);
            if (claimed != null && infirmAdult(claimed, adultFromAge)) {
                barred.add(claimed);
            }
            options.add(deceased.withClaims(claims.toBuilder()
                    .eligibleDependant(dependant)
                    .barredCaregivers(barred)
                    // s. 118(4)(a): claiming (b) for one, entitled to it for no other.
                    .entitledEligibleDependants(List.of())
                    .build()));
        }
        return options;
    }

    /**
     * The dependants the final return's claims leave the person entitled to the amount for an eligible dependant for,
     * the one claimed there among them: a separate return claiming neither (a) nor (b) has the final return's
     * entitlements (s. 70(2)(c)), for a province's like credits to choose among (TaxpayerIncome.Claims's
     * provincialChoices); one claiming either has none beside its own (s. 118(4)(a)).
     */
    private static List<ClaimedDependant> entitledOnTheFinalReturn(TaxpayerIncome.Claims finalClaims) {
        var entitled = new ArrayList<ClaimedDependant>();
        var onFinal = finalClaims.eligibleDependant();
        if (onFinal != null) {
            entitled.add(onFinal);
        }
        entitled.addAll(finalClaims.entitledEligibleDependants());
        return entitled;
    }

    private static boolean infirmAdult(ClaimedDependant dependant, int adultFromAge) {
        return dependant.infirm() && dependant.age() >= adultFromAge;
    }

    /**
     * The separate return of a death's rights or things: the employment income owed, with the amounts of s. 118(1) and
     * (2) again (the basic, age, spouse and dependants' amounts, claimed as on the final return: s. 70(2)(c) gives the
     * deductions the taxpayer was entitled to, s. 118.93 capping none of s. 118(1)), no CPP or EI, nothing split,
     * deducted or carried; a spouse's unused amounts transfer to the final return only. With neither return's s.
     * 118.93 claims given, the s. 118.3 amounts (the person's and a dependant's) and the s. 118.2 amount are what the
     * final return leaves of them ({@link RightsOrThingsReturns#sharedOnFinalReturn}), and so is the Canada employment
     * amount; beside claims given, each line is as given, and each left out the deceased's own entitlement on it,
     * held with the others to what one return's total leaves ({@code SeparateReturnFiling.restOfTheTotal}). The gifts
     * the final return
     * leaves are claimed on it too (s. 70(2)(c)), within the deceased's income as the final return has it (s. 118.1(1)
     * "total gifts" (a)(ii), the year of death) and s. 118.93's cap ({@link RightsOrThingsReturns#donationCreditLeft}).
     */
    static TaxpayerIncome.LineCaps separateFederalCaps(
            Shared left, PersonalTaxRequest.@Nullable SeparateReturnClaims rc) {
        return TaxpayerIncome.LineCaps.builder()
                .disability(
                        rc != null && rc.findDisabilityAmount().isPresent()
                                ? rc.findDisabilityAmount().get()
                                : left.federalOwnDisability())
                .dependantDisability(
                        rc != null
                                        && rc.findDisabilityAmountTransferredFromDependant()
                                                .isPresent()
                                ? rc.findDisabilityAmountTransferredFromDependant()
                                        .get()
                                : left.federalDependantDisability())
                .medicalExpenses(
                        rc != null && rc.findAllowableMedicalExpenses().isPresent()
                                ? rc.findAllowableMedicalExpenses().get()
                                : left.federalMedical())
                .canadaEmployment(
                        rc == null ? null : rc.findCanadaEmploymentAmount().orElse(null))
                .tuition(
                        rc != null && rc.findTuitionAmount().isPresent()
                                ? rc.findTuitionAmount().get()
                                : Money.ZERO)
                .tuitionFromChildren(
                        rc != null && rc.findTuitionTransferredFromChild().isPresent()
                                ? rc.findTuitionTransferredFromChild().get()
                                : Money.ZERO)
                .homeBuyers(
                        rc != null && rc.findHomeBuyersAmount().isPresent()
                                ? rc.findHomeBuyersAmount().get()
                                : Money.ZERO)
                .adoptionExpenses(
                        rc != null && rc.findAdoptionExpenses().isPresent()
                                ? rc.findAdoptionExpenses().get()
                                : Money.ZERO)
                .pension(
                        rc != null && rc.findPensionAmount().isPresent()
                                ? rc.findPensionAmount().get()
                                : Money.ZERO)
                .cppEi(
                        rc != null && rc.findCppEiAmounts().isPresent()
                                ? rc.findCppEiAmounts().get()
                                : Money.ZERO)
                .build();
    }

    static TaxpayerIncome.LineCaps separateProvincialCaps(
            Shared left, PersonalTaxRequest.@Nullable SeparateReturnClaims rc) {
        return TaxpayerIncome.LineCaps.builder()
                .disability(
                        rc != null && rc.findProvincialDisabilityAmount().isPresent()
                                ? rc.findProvincialDisabilityAmount().get()
                                : left.provincialOwnDisability())
                .dependantDisability(
                        rc != null
                                        && rc.findProvincialDisabilityAmountTransferredFromDependant()
                                                .isPresent()
                                ? rc.findProvincialDisabilityAmountTransferredFromDependant()
                                        .get()
                                : left.provincialDependantDisability())
                .medicalExpenses(
                        rc != null
                                        && rc.findProvincialAllowableMedicalExpenses()
                                                .isPresent()
                                ? rc.findProvincialAllowableMedicalExpenses().get()
                                : left.provincialMedical())
                .tuition(
                        rc != null && rc.findProvincialTuitionAmount().isPresent()
                                ? rc.findProvincialTuitionAmount().get()
                                : Money.ZERO)
                .adoptionExpenses(
                        rc != null && rc.findProvincialAdoptionExpenses().isPresent()
                                ? rc.findProvincialAdoptionExpenses().get()
                                : Money.ZERO)
                .pension(
                        rc != null && rc.findProvincialPensionAmount().isPresent()
                                ? rc.findProvincialPensionAmount().get()
                                : Money.ZERO)
                .cppEi(
                        rc != null && rc.findProvincialCppEiAmounts().isPresent()
                                ? rc.findProvincialCppEiAmounts().get()
                                : Money.ZERO)
                .build();
    }
}
