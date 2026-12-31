package com.jagsits.financial.common.id;

import com.fasterxml.jackson.annotation.JsonCreator;

public final class ShareClassId extends StringId {

    private ShareClassId(String value) {
        super(value);
    }

    @JsonCreator
    public static ShareClassId of(String value) {
        return new ShareClassId(value);
    }
}
