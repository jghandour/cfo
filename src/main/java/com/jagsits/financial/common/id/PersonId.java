package com.jagsits.financial.common.id;

import com.fasterxml.jackson.annotation.JsonCreator;
import java.util.Optional;

public final class PersonId extends StringId implements PartyId {

    private PersonId(String value) {
        super(value);
    }

    @JsonCreator
    public static PersonId of(String value) {
        return new PersonId(value);
    }

    @Override
    public Optional<PersonId> findPerson() {
        return Optional.of(this);
    }
}
