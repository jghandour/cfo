package com.jagsits.financial.common.id;

import com.fasterxml.jackson.annotation.JsonCreator;
import java.util.Optional;

public sealed interface PartyId extends Id permits PersonId, CorporationId, TrustId, UnresolvedId {

    @JsonCreator
    static PartyId of(String value) {
        return new UnresolvedId(value);
    }

    default Optional<PersonId> findPerson() {
        return Optional.empty();
    }

    /** The person this names, for a reader that handles persons only; a party that isn't one is a bug there. */
    default PersonId requirePerson() {
        return findPerson().orElseThrow(() -> new IllegalStateException("Not a person: " + this));
    }

    default Optional<CorporationId> findCorporation() {
        return Optional.empty();
    }

    default Optional<TrustId> findTrust() {
        return Optional.empty();
    }

    default boolean resolved() {
        return true;
    }
}
