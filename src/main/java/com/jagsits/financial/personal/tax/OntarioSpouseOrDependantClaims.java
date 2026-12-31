package com.jagsits.financial.personal.tax;

import static com.jagsits.financial.common.Maps.getRequired;
import static com.jagsits.financial.personal.tax.HouseholdClaims.PROVINCIAL_CLAIM_UNFILEABLE;

import com.jagsits.financial.common.id.PersonId;
import java.util.List;
import java.util.Optional;

/**
 * Taxation Act, 2007's spouse amount (s. 9(3)) and amount for an eligible dependant (s. 9(4)), each the person's own
 * choice (s. 9(1) "may deduct"): what the claims given may not be, before the returns are worked. The dependant named by
 * one given as not claiming the spouse amount, for one dependant only (s. 8 para. 6 applying ITA s. 118(4)(a)), by one
 * whose facts may entitle them to ITA s. 118(1)(b) for them (s. 9(4): "entitled to a deduction under paragraph 118 (1)
 * (b)"): among the dependant's claimants who may claim it for them ((b)(ii)), without a spouse at some time in the
 * year ((b)(i)), claiming (b) for no other dependant on the return (s. 118(4)(a)), one claimant only (s. 8 para. 6
 * applying s. 118(4)(b)).
 */
final class OntarioSpouseOrDependantClaims {

    private OntarioSpouseOrDependantClaims() {}

    /** s. 9(3): a spouse in the year whom they support. */
    static Optional<String> spouseAmountRefused(
            PersonalTaxRules.ProvincialClaims claims, int person, boolean rightsOrThings) {
        var request = claims.request();
        var p = request.getPeople().get(person);
        return Boolean.TRUE.equals(p.findClaimsProvincialSpouseAmount(rightsOrThings)
                                .orElse(null))
                        && (!request.spouseInTheYear(p.getId()) || !p.isSupportsSpouse())
                ? Optional.of("must be a claim the return's federal entitlements leave the province's credits: the"
                        + " spouse amount requires a supported spouse")
                : Optional.empty();
    }

    /** s. 9(4) and s. 8 para. 6, the claimant named one of the people. */
    static Optional<String> eligibleDependantRefused(
            PersonalTaxRules.ProvincialClaims claims, int dependant, boolean rightsOrThings) {
        var request = claims.request();
        var naming = EligibleDependantNaming.provincial(rightsOrThings);
        var claimant = Optional.ofNullable(naming.claimant(claims.dependants().get(dependant)))
                .orElseThrow(() -> new IllegalArgumentException("No claimant named for dependant " + dependant));
        var person = request.getPeople().stream()
                .filter(p -> p.getId().equals(claimant))
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("Not one of the people: " + claimant));
        var income = getRequired(claims.incomes(), claimant);
        boolean couple = request.twoOfACouple();
        if (!DependantClaimants.qualifies(claims.dependants().get(dependant), claimant, claims.adultFromAge())
                || !DependantClaimants.withoutSpouseAtSomeTime(income, couple)
                || claimsFederalSpouseAmount(income, rightsOrThings)
                || claimsFederalAmountForAnother(claims.dependants(), dependant, claimant, rightsOrThings)) {
            // s. 9(4) needs the entitlement to ITA s. 118(1)(b), which the final return's claim of (a) leaves on
            // neither return ((b)'s opening words), nor the separate return's on that one, and the return's claim of
            // (b) for another dependant leaves for this one on neither (s. 118(4)(a)).
            return Optional.of(PROVINCIAL_CLAIM_UNFILEABLE);
        }
        if (!Boolean.FALSE.equals(
                person.findClaimsProvincialSpouseAmount(rightsOrThings).orElse(null))) {
            return Optional.of("must be given with " + (rightsOrThings ? "rightsOrThingsReturn." : "")
                    + "claimsProvincialSpouseAmount false: one of the spouse amount and an amount for an eligible"
                    + " dependant (s. 118(4)(a))");
        }
        // s. 8 para. 6 applies s. 118(4)(a) and (b) to the credits deducted: one named for the amount on two dependants
        // is refused on each naming (s. 118(4)(a)'s rule), and one claimant only, none where those entitled fail to
        // agree.
        return naming.oneOnlyRefused(claims.dependants(), dependant, claimant, request.coupleAllYear());
    }

    /**
     * Whether the person, supporting their spouse, claims the federal spouse amount where it bars (b) for the return:
     * on the final return for both, on the separate return of rights or things for that one.
     */
    private static boolean claimsFederalSpouseAmount(TaxpayerIncome income, boolean rightsOrThings) {
        return income.credits().supportsSpouse()
                && (Boolean.TRUE.equals(income.elections().claimsSpouseAmount())
                        || (rightsOrThings
                                && Boolean.TRUE.equals(income.separateReturns().claimsSpouseAmount())));
    }

    /**
     * Whether the claimant's return claims ITA s. 118(1)(b) for a dependant other than the one at {@code dependant}, as
     * given: s. 118(4)(a) leaves one deducting (b) for one person entitled to it for no other. The separate return
     * of rights or things has its own claim of (b) where it names one, else the final return's entitlements (s.
     * 70(2)(c)).
     *
     * @param dependants each naming another rule refuses read as not given
     */
    private static boolean claimsFederalAmountForAnother(
            List<ClaimedDependant> dependants, int dependant, PersonId claimant, boolean rightsOrThings) {
        boolean ownClaim =
                rightsOrThings && dependants.stream().anyMatch(d -> claimant.equals(d.rightsOrThingsClaimant()));
        for (int j = 0; j < dependants.size(); j++) {
            var d = dependants.get(j);
            if (j != dependant
                    && claimant.equals(ownClaim ? d.rightsOrThingsClaimant() : d.eligibleDependantClaimant())) {
                return true;
            }
        }
        return false;
    }
}
