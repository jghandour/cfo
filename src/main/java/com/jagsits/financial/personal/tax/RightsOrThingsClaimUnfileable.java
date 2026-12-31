package com.jagsits.financial.personal.tax;

import com.jagsits.financial.common.id.PersonId;
import java.io.Serial;
import java.util.List;

/**
 * A separate return of rights or things' given claim (its spouse amount, or an amount for an eligible dependant, or
 * neither) that the household's returns leave it in none of their options (s. 70(2)(c), s. 118(4)): the calculator
 * refuses it on the person's field.
 */
final class RightsOrThingsClaimUnfileable extends RuntimeException {

    @Serial
    private static final long serialVersionUID = 1L;

    @SuppressWarnings("serial") // never serialized: caught where the request is validated
    private final List<PersonId> ids;

    RightsOrThingsClaimUnfileable(List<PersonId> ids) {
        super("separate return's claim unfileable: " + ids);
        this.ids = List.copyOf(ids);
    }

    List<PersonId> ids() {
        return ids;
    }
}
