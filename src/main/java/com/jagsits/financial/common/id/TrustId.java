package com.jagsits.financial.common.id;

import com.fasterxml.jackson.annotation.JsonCreator;
import java.util.Optional;

public final class TrustId extends StringId implements PartyId {

    private TrustId(String value) {
        super(value);
    }

    @JsonCreator
    public static TrustId of(String value) {
        return new TrustId(value);
    }

    /** The estate of one who died, a trust of its own (s. 104(1)), for whatever it holds that no heir takes. */
    public static TrustId estateOf(PersonId deceased) {
        return of(deceased.value() + "-estate");
    }

    @Override
    public Optional<TrustId> findTrust() {
        return Optional.of(this);
    }
}
