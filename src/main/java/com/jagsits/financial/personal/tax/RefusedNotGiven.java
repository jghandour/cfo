package com.jagsits.financial.personal.tax;

import com.jagsits.financial.common.Province;
import java.util.Collection;
import java.util.function.Predicate;

/** R1's request (docs/testing.md, Reference models): the request with every field a refusal names read as not given. */
final class RefusedNotGiven {

    private RefusedNotGiven() {}

    /**
     * {@code request} with every field {@code refused} names read as not given ({@link RefusedField#notGiven}).
     *
     * @param ownChoice whether a province's spouse amount and amount for an eligible dependant are the return's own
     *     choice ({@link ProvincialTax#ownSpouseOrDependantChoice})
     */
    static PersonalTaxRequest read(
            PersonalTaxRequest request, Collection<Refusal> refused, Predicate<Province> ownChoice) {
        var read = request;
        for (var refusal : refused) {
            read = refusal.field().notGiven(read, ownChoice);
        }
        return read;
    }
}
