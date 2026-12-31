package com.jagsits.financial.common.id;

import com.fasterxml.jackson.annotation.JsonCreator;

public final class IncomeTargetId extends StringId {

    private IncomeTargetId(String value) {
        super(value);
    }

    @JsonCreator
    public static IncomeTargetId of(String value) {
        return new IncomeTargetId(value);
    }
}
