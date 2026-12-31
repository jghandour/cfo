package com.jagsits.financial.common.id;

import com.fasterxml.jackson.annotation.JsonCreator;

public final class BusinessId extends StringId {

    private BusinessId(String value) {
        super(value);
    }

    @JsonCreator
    public static BusinessId of(String value) {
        return new BusinessId(value);
    }
}
