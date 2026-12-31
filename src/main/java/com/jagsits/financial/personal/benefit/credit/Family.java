package com.jagsits.financial.personal.benefit.credit;

import static java.util.Objects.requireNonNull;

import com.jagsits.financial.common.Money;
import java.time.LocalDate;
import java.util.List;
import lombok.Builder;

/**
 * The recipient's household for a month, as the credits are worked out on it.
 *
 * @param ownNetIncome   the recipient's net income in the base year: s. 122.5(3.005)(f)'s "income", the single
 *     supplement's phase-in
 * @param adjustedIncome s. 122.5(1)'s: the recipient's and their spouse's base-year incomes as if nothing were
 *     deductible under s. 20(1)(ww) (split income in them), what the credits are reduced on
 */
@Builder(toBuilder = true)
record Family(
        LocalDate birthDate, boolean spouse, List<Dependant> dependants, Money ownNetIncome, Money adjustedIncome) {

    Family {
        requireNonNull(birthDate);
        dependants = List.copyOf(dependants);
        requireNonNull(ownNetIncome);
        requireNonNull(adjustedIncome);
    }

    int children() {
        return dependants.size();
    }

    boolean hasSharedCustody() {
        return dependants.stream().anyMatch(Dependant::sharedCustody);
    }

    /** s. 122.5(3.005)(c). */
    boolean hasEligibleDependant() {
        return dependants.stream().anyMatch(Dependant::eligibleDependant);
    }

    /**
     * The family as if the recipient weren't an eligible individual for the children they share custody of (s.
     * 122.5(3.06) B; s. 122.5(6)(b) then makes them none of the recipient's qualified dependants).
     */
    Family withoutSharedCustody() {
        return toBuilder()
                .dependants(dependants.stream().filter(d -> !d.sharedCustody()).toList())
                .build();
    }

    @Builder(toBuilder = true)
    record Dependant(boolean sharedCustody, boolean eligibleDependant) {}
}
