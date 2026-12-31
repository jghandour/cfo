package com.jagsits.financial.common.id;

import com.fasterxml.jackson.annotation.JsonCreator;

public final class SpousalLoanId extends StringId {

    private SpousalLoanId(String value) {
        super(value);
    }

    @JsonCreator
    public static SpousalLoanId of(String value) {
        return new SpousalLoanId(value);
    }
}
