package com.jagsits.financial.personal.tax;

import com.jagsits.financial.common.id.PersonId;
import java.io.Serial;

/**
 * A province's spouse amount or amount for an eligible dependant given for a return whose claims leave it no such
 * choice: the household's search tries another option, and the calculator refuses it on the person's field where none
 * is left.
 */
final class ProvincialClaimUnfileable extends RuntimeException {

    @Serial
    private static final long serialVersionUID = 1L;

    @SuppressWarnings("serial") // never serialized: caught where the request is validated
    private final PersonId claimant;

    private final boolean rightsOrThings;

    ProvincialClaimUnfileable(PersonId claimant, boolean rightsOrThings) {
        super("province's claim unfileable: " + claimant, null, false, false);
        this.claimant = claimant;
        this.rightsOrThings = rightsOrThings;
    }

    PersonId claimant() {
        return claimant;
    }

    boolean rightsOrThings() {
        return rightsOrThings;
    }
}
