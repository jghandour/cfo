package com.jagsits.financial.common.id;

import com.fasterxml.jackson.annotation.JsonCreator;

public final class IncomeId extends StringId {

    private IncomeId(String value) {
        super(value);
    }

    @JsonCreator
    public static IncomeId of(String value) {
        return new IncomeId(value);
    }
}
