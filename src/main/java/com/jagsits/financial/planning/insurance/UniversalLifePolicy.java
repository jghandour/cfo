package com.jagsits.financial.planning.insurance;

import com.fasterxml.jackson.annotation.JsonIgnore;
import lombok.EqualsAndHashCode;
import lombok.ToString;
import lombok.experimental.SuperBuilder;
import lombok.extern.jackson.Jacksonized;

@EqualsAndHashCode(callSuper = true)
@ToString(callSuper = true)
@SuperBuilder(toBuilder = true)
@Jacksonized
final class UniversalLifePolicy extends PermanentPolicy {

    @JsonIgnore
    @Override
    public Type getType() {
        return Type.UNIVERSAL_LIFE;
    }
}
