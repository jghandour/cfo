package com.jagsits.financial.personal.tax;

import static com.jagsits.financial.personal.tax.HouseholdClaims.ONE_CLAIMANT_ONLY;
import static com.jagsits.financial.personal.tax.HouseholdClaims.ONE_DEPENDANT_ONLY;

import com.jagsits.financial.common.id.PersonId;
import java.util.List;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;

/**
 * A dependant's claims naming who claims the amount for an eligible dependant (line 30400) or a province's like credit,
 * on the final return or the separate return of rights or things (s. 70(2)(c)): the mechanics every naming's rules
 * share. Each jurisdiction's own rule of who may be named is its own (federal in the calculator, a province's in its
 * {@link ProvincialTax#eligibleDependantRefused}).
 */
@RequiredArgsConstructor
enum EligibleDependantNaming {
    FEDERAL(RefusedField.DependantClaim.ELIGIBLE_DEPENDANT_CLAIMANT_ID),
    FEDERAL_RIGHTS_OR_THINGS(RefusedField.DependantClaim.RIGHTS_OR_THINGS_ELIGIBLE_DEPENDANT_CLAIMANT_ID),
    PROVINCIAL(RefusedField.DependantClaim.PROVINCIAL_ELIGIBLE_DEPENDANT_CLAIMANT_ID),
    PROVINCIAL_RIGHTS_OR_THINGS(RefusedField.DependantClaim.RIGHTS_OR_THINGS_PROVINCIAL_ELIGIBLE_DEPENDANT_CLAIMANT_ID);

    private final RefusedField.DependantClaim field;

    static EligibleDependantNaming provincial(boolean rightsOrThings) {
        return rightsOrThings ? PROVINCIAL_RIGHTS_OR_THINGS : PROVINCIAL;
    }

    boolean rightsOrThings() {
        return this == FEDERAL_RIGHTS_OR_THINGS || this == PROVINCIAL_RIGHTS_OR_THINGS;
    }

    boolean isProvincial() {
        return this == PROVINCIAL || this == PROVINCIAL_RIGHTS_OR_THINGS;
    }

    /** The request's field the naming of the dependant at {@code index} is. */
    RefusedField field(int index) {
        return RefusedField.dependant(index, field);
    }

    @Nullable
    PersonId claimant(ClaimedDependant dependant) {
        return switch (this) {
            case FEDERAL -> dependant.eligibleDependantClaimant();
            case FEDERAL_RIGHTS_OR_THINGS -> dependant.rightsOrThingsClaimant();
            case PROVINCIAL -> dependant.finalReturnProvincialClaimant();
            case PROVINCIAL_RIGHTS_OR_THINGS -> dependant.rightsOrThingsProvincialClaimant();
        };
    }

    /**
     * The claimant's naming for the dependant at {@code index} refused past who may be named: one naming the amount on
     * the return for two dependants (s. 118(4)(a), which a province's rules apply to its credit), or another of the
     * household naming it on either return for the same dependant, or of a couple keeping one home all year for anyone
     * (s. 118(4)(b), "the same person or domestic establishment").
     */
    Optional<String> oneOnlyRefused(
            List<ClaimedDependant> dependants, int index, PersonId claimant, boolean coupleAllYear) {
        if (dependants.stream().filter(d -> claimant.equals(claimant(d))).count() > 1) {
            return Optional.of(ONE_DEPENDANT_ONLY);
        }
        return namedByAnother(dependants, index, claimant, coupleAllYear)
                ? Optional.of(ONE_CLAIMANT_ONLY)
                : Optional.empty();
    }

    private boolean namedByAnother(
            List<ClaimedDependant> dependants, int index, PersonId claimant, boolean coupleAllYear) {
        var namings = isProvincial()
                ? List.of(PROVINCIAL, PROVINCIAL_RIGHTS_OR_THINGS)
                : List.of(FEDERAL, FEDERAL_RIGHTS_OR_THINGS);
        for (int j = 0; j < dependants.size(); j++) {
            if (j != index && !coupleAllYear) {
                continue;
            }
            var d = dependants.get(j);
            if (namings.stream().map(naming -> naming.claimant(d)).anyMatch(id -> id != null && !id.equals(claimant))) {
                return true;
            }
        }
        return false;
    }
}
