package com.jagsits.financial.common.id;

import com.fasterxml.jackson.annotation.JsonCreator;
import java.util.Optional;

public final class CorporationId extends StringId implements PartyId, FundingSourceId {

    private CorporationId(String value) {
        super(value);
    }

    @JsonCreator
    public static CorporationId of(String value) {
        return new CorporationId(value);
    }

    @Override
    public Optional<CorporationId> findCorporation() {
        return Optional.of(this);
    }
}
