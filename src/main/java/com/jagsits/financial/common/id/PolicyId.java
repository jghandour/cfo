package com.jagsits.financial.common.id;

import com.fasterxml.jackson.annotation.JsonCreator;

public final class PolicyId extends StringId {

    private PolicyId(String value) {
        super(value);
    }

    @JsonCreator
    public static PolicyId of(String value) {
        return new PolicyId(value);
    }
}
