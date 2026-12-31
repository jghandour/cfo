package com.jagsits.financial.common.id;

import com.fasterxml.jackson.annotation.JsonCreator;

public final class PropertyId extends StringId {

    private PropertyId(String value) {
        super(value);
    }

    @JsonCreator
    public static PropertyId of(String value) {
        return new PropertyId(value);
    }
}
