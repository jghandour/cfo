package com.jagsits.financial.personal.tax.specification;

import com.jagsits.financial.common.specification.personal.PersonalTaxEngine;
import com.jagsits.financial.common.specification.property.Arbitrary;
import com.jagsits.financial.personal.tax.PersonalTaxRequest;

/**
 * The comparison's generated households as the calculator's requests, for the properties of the calculator itself
 * (what it files given its own elections) that need the comparison's draws and not its model.
 */
public final class PersonalTaxRequestsEngine {

    private PersonalTaxRequestsEngine() {}

    /** The comparison's households, each as the request {@link PersonalTaxEngine} maps it to. */
    public static Arbitrary<PersonalTaxRequest> requests() {
        return PersonalTaxGenerators.households().map(h -> switch (h) {
            case PersonalTaxGenerators.Household.Single(var person) -> PersonalTaxEngine.request(person);
            case PersonalTaxGenerators.Household.Couple(var couple) -> PersonalTaxEngine.request(couple);
            case PersonalTaxGenerators.Household.Pair(var first, var second) ->
                PersonalTaxEngine.request(first, second);
        });
    }
}
