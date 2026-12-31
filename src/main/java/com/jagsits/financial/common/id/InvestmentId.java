package com.jagsits.financial.common.id;

import com.fasterxml.jackson.annotation.JsonCreator;

public final class InvestmentId extends StringId {

    private InvestmentId(String value) {
        super(value);
    }

    @JsonCreator
    public static InvestmentId of(String value) {
        return new InvestmentId(value);
    }
}
